package dev.rivoo.minecraft.core.platform;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * O que um remetente de comando recebeu, inclusive depois que o comando voltou (plugin que responde
 * em outra thread, como o LuckPerms). Usado nos proxies, onde cada comando de entrega roda com um
 * remetente próprio: a resposta tem dono certo. {@link #settled()} completa quando o plugin fica quieto.
 */
public final class ReplyCollector {
    /** Sem nenhuma linha nesse tempo depois do comando, não vem resposta. */
    static final long SILENT_MS = 1000;
    /** Depois da última linha, esse tempo sem outra fecha a resposta. */
    static final long QUIET_MS = 300;
    /** Nunca mais que isso. */
    static final long MAX_MS = 4000;

    private static final ScheduledExecutorService TIMER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Rivoo-respostas");
        t.setDaemon(true);
        return t;
    });

    private final List<String> lines = new CopyOnWriteArrayList<>();
    private final CompletableFuture<List<String>> settled = new CompletableFuture<>();
    private volatile long lastAt;
    private volatile long startedAt;
    private volatile ScheduledFuture<?> tick;

    /** Uma linha que o remetente recebeu (qualquer thread). */
    public void add(String line) {
        if (line == null || settled.isDone() || lines.size() >= 50) return;
        lines.add(line);
        lastAt = System.currentTimeMillis();
    }

    /** O que chegou até agora. */
    public List<String> now() {
        return new ArrayList<>(lines);
    }

    /** Começa a esperar o fim da resposta (chame quando o comando voltar). */
    public CompletableFuture<List<String>> settled() {
        if (tick == null) {
            startedAt = System.currentTimeMillis();
            try {
                tick = TIMER.scheduleWithFixedDelay(this::check, 50, 50, TimeUnit.MILLISECONDS);
            } catch (RuntimeException e) {
                settled.complete(now());
            }
        }
        return settled;
    }

    private void check() {
        long now = System.currentTimeMillis();
        long last = lastAt;
        boolean done = last == 0 ? now - startedAt >= SILENT_MS : now - Math.max(last, startedAt) >= QUIET_MS;
        if (done || now - startedAt >= MAX_MS) {
            if (tick != null) tick.cancel(false);
            settled.complete(now());
        }
    }
}
