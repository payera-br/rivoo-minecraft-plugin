package dev.rivoo.minecraft.core.delivery;

import dev.rivoo.minecraft.core.api.AckResult;
import dev.rivoo.minecraft.core.api.ApiException;
import dev.rivoo.minecraft.core.api.CommandPage;
import dev.rivoo.minecraft.core.api.CommandRun;
import dev.rivoo.minecraft.core.api.OnlinePlayer;
import dev.rivoo.minecraft.core.api.RivooApi;
import dev.rivoo.minecraft.core.platform.Scheduler;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Consome a fila de comandos da conexão (POST /v1/agent/commands em long-poll, dizendo quem está online,
 * + POST /v1/agent/commands/ack com o resultado de cada um). Consulta async; execução na thread do jogo;
 * ack async. O flag busy é sempre liberado. Atraso e repetição são da Rivoo: um comando só aparece na
 * fila quando vence e dá para executar, e a próxima repetição é agendada a partir do ack.
 */
public final class CommandPoller implements Runnable {
    static final int PAGE = 100;

    private final RivooApi api;
    private final int waitSeconds;
    private final Scheduler scheduler;
    private final Function<List<CommandRun>, List<AckResult>> runSync;
    /** Thread assíncrona: o resultado final dos comandos cuja resposta chega depois (antes do ack). */
    private final java.util.function.UnaryOperator<List<AckResult>> settle;
    private final Supplier<List<OnlinePlayer>> online;
    private final Consumer<List<CommandPage.SlotWait>> onNeedSlots;
    private final Consumer<List<String>> onAcked;
    private final Logger log;
    private final Clock clock;
    private final Runnable onUnauthorized;
    private final Runnable flushAcks;
    private volatile boolean stopped;
    private final AtomicBoolean busy = new AtomicBoolean(false);
    /** Alguém entrou durante a consulta: a próxima sai assim que esta terminar, sem esperar o intervalo. */
    private volatile boolean kicked;
    /** Pedida uma interrupção que esperou: no máximo uma por {@link #KICK_EVERY} (vários entrando juntos). */
    private volatile boolean interruptWanted;
    private volatile Instant lastInterrupt = Instant.EPOCH;
    static final java.time.Duration KICK_EVERY = java.time.Duration.ofSeconds(1);
    private volatile Instant backoffUntil = Instant.EPOCH;
    private volatile long backoffSeconds = 5;
    public CommandPoller(RivooApi api, int waitSeconds, Scheduler scheduler, Supplier<List<OnlinePlayer>> online,
                         Function<List<CommandRun>, List<AckResult>> runSync,
                         java.util.function.UnaryOperator<List<AckResult>> settle, Consumer<List<String>> onAcked,
                         Consumer<List<CommandPage.SlotWait>> onNeedSlots, Logger log, Clock clock,
                         Runnable onUnauthorized, Runnable flushAcks) {
        this.flushAcks = flushAcks;
        this.online = online;
        this.onNeedSlots = onNeedSlots;
        this.onAcked = onAcked;
        this.onUnauthorized = onUnauthorized;
        this.api = api;
        this.waitSeconds = waitSeconds;
        this.scheduler = scheduler;
        this.runSync = runSync;
        this.settle = settle;
        this.log = log;
        this.clock = clock;
    }

    boolean busy() {
        return busy.get();
    }

    /**
     * Quem está online mudou (um jogador entrou): a consulta aberta levou a lista velha e a Rivoo só
     * devolveria o que é dele quando ela vencesse. Encerra essa consulta e manda outra na hora.
     */
    public void kick() {
        if (stopped) return;
        kicked = true;
        interruptWanted = true;
        interruptIfDue();
    }

    /**
     * Interrompe a consulta aberta se alguém pediu e já passou {@link #KICK_EVERY} da última vez: um
     * servidor reiniciando (todo mundo entra junto) faz uma consulta por segundo, não uma por jogador.
     * O motor chama a cada segundo.
     */
    void interruptIfDue() {
        if (stopped || !interruptWanted) return;
        Instant now = clock.instant();
        if (now.isBefore(lastInterrupt.plus(KICK_EVERY))) return;
        interruptWanted = false;
        lastInterrupt = now;
        api.interruptPoll();
        if (!busy.get()) scheduler.async(this);
    }

    /** A próxima consulta sai logo depois do ack desta (há comando adiado esperando), sem o intervalo. */
    void again() {
        kicked = true;
    }

    /** Motor parado ou trocado: uma consulta ainda aberta (long-poll) não executa nada ao voltar. */
    public void stop() {
        stopped = true;
    }

    @Override
    public void run() {
        if (stopped) return;
        if (clock.instant().isBefore(backoffUntil) || !busy.compareAndSet(false, true)) return;
        kicked = false;
        interruptWanted = false; // esta consulta já leva a lista nova
        boolean handedOff = false;
        try {
            // Stored acks go out every cycle: a run the API expired or canceled never comes back in the queue.
            try {
                flushAcks.run();
            } catch (RuntimeException e) {
                log.fine("Acks guardados ficam para o próximo ciclo: " + e);
            }
            CommandPage page = api.pollCommands(waitSeconds, PAGE, online.get());
            backoffSeconds = 5;
            if (!stopped && !page.needSlots().isEmpty()) scheduler.sync(() -> onNeedSlots.accept(page.needSlots()));
            if (stopped || page.runs().isEmpty()) return;
            scheduler.sync(() -> runAndAck(page));
            handedOff = true;
        } catch (ApiException e) {
            if (e.unauthorized()) {
                stopped = true; // chave revogada não volta sozinha: só um pareamento ou rivoo secret (motor novo)
                onUnauthorized.run();
                return;
            }
            long wait = backOff(e.rateLimited() ? e.retryAfterSeconds : 0);
            log.warning((e.rateLimited() ? "Rate limit na fila de comandos (429)" : "Erro consultando a fila de comandos: " + e.getMessage())
                    + ". Pausando por " + wait + "s");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            long wait = backOff(0);
            log.warning("Falha consultando a fila de comandos: " + e + ". Pausando por " + wait + "s");
        } finally {
            if (!handedOff) release();
        }
    }

    /** Libera a próxima consulta; se alguém entrou enquanto esta estava aberta, ela sai já. */
    private void release() {
        busy.set(false);
        if (kicked && !stopped) {
            try {
                scheduler.async(this);
            } catch (RuntimeException e) {
                log.fine("Consulta extra não agendada: " + e);
            }
        }
    }

    /** Pausa de 5 s, dobrando até 120 s (ou o Retry-After, se maior) enquanto os erros seguirem. */
    private long backOff(long retryAfterSeconds) {
        long wait = Math.max(retryAfterSeconds, backoffSeconds);
        backoffUntil = clock.instant().plusSeconds(wait);
        backoffSeconds = Math.min(backoffSeconds * 2, 120);
        return wait;
    }

    /** Thread do jogo. */
    private void runAndAck(CommandPage page) {
        List<CommandRun> runs = page.runs();
        if (stopped) {
            release();
            return;
        }
        List<AckResult> ackable;
        try {
            ackable = runSync.apply(runs);
        } catch (RuntimeException e) {
            log.warning("Falha ao executar comandos da fila: " + e);
            release();
            return;
        }
        if (ackable.isEmpty()) {
            release(); // o jogador saiu entre a consulta e a execução: fica na fila
            return;
        }
        try {
            scheduler.async(() -> {
                try {
                    // A page holds at most PAGE (100) runs, the API's ack limit; chunked anyway.
                    List<AckResult> results = settle.apply(ackable);
                    for (List<AckResult> chunk : DeliveryEngine.chunks(results)) onAcked.accept(api.ackCommands(chunk));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (Exception e) {
                    // sem ack o run volta na próxima consulta e recebe o ack guardado (acks.json), sem rodar de novo
                    log.warning("Falha no ack de " + ackable.size() + " comando(s): " + e.getMessage());
                } finally {
                    release();
                }
            });
        } catch (RuntimeException e) {
            log.warning("Falha ao agendar o ack de " + ackable.size() + " comando(s): " + e);
            release();
        }
    }
}
