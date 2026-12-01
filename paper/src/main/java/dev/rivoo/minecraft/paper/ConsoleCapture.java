package dev.rivoo.minecraft.paper;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Lê o que o console recebe enquanto um comando de entrega roda. Um comando de plugin rodado pelo
 * console responde no log ("Error: Player not found."): um appender no logger raiz guarda as linhas
 * que a própria thread do jogo registra durante o comando, e só elas. O raiz do servidor é síncrono
 * (o Async fica atrás dele), então a resposta chega antes do comando terminar.
 * <p>
 * Plugin que responde em outra thread (o LuckPerms, em "luckperms-command-executor"; quem usa o
 * agendador do Bukkit, em "Craft Scheduler Thread - N - Plugin"): {@link #later} abre uma janela que
 * guarda as linhas das threads com o nome do plugin, até ele ficar quieto.
 */
final class ConsoleCapture {
    private static final String NAME = "RivooCommandReplies";

    /** Sem nenhuma linha nesse tempo, o plugin não vai responder. */
    static final long SILENT_MS = 1000;
    /** Depois da última linha, esse tempo sem outra fecha a resposta. */
    static final long QUIET_MS = 300;
    /** Nunca mais que isso. */
    static final long MAX_MS = 4000;

    private final ThreadLocal<List<String>> lines = new ThreadLocal<>();
    private final List<Window> windows = new CopyOnWriteArrayList<>();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "Rivoo-respostas");
        t.setDaemon(true);
        return t;
    });
    private final Appender appender = new Appender();
    private final LoggerContext context;

    private ConsoleCapture(LoggerContext context) {
        this.context = context;
    }

    /** Null quando o servidor não usa o log4j-core (aí ninguém lê a resposta, como antes). */
    static ConsoleCapture install() {
        try {
            if (!(LogManager.getContext(false) instanceof LoggerContext ctx)) return null;
            ConsoleCapture c = new ConsoleCapture(ctx);
            c.appender.start();
            ctx.getConfiguration().getRootLogger().addAppender(c.appender, null, null);
            ctx.updateLoggers();
            return c;
        } catch (LinkageError | RuntimeException e) {
            return null;
        }
    }

    void uninstall() {
        try {
            context.getConfiguration().getRootLogger().removeAppender(NAME);
            context.updateLoggers();
            appender.stop();
        } catch (LinkageError | RuntimeException ignored) {
            // servidor desligando
        }
        timer.shutdownNow();
        for (Window w : windows) w.close();
    }

    /** Roda e devolve o resultado com as linhas que o console recebeu nesse meio-tempo. */
    <T> Captured<T> during(Supplier<T> run) {
        List<String> got = new ArrayList<>();
        lines.set(got);
        try {
            return new Captured<>(run.get(), got);
        } finally {
            lines.remove();
        }
    }

    record Captured<T>(T value, List<String> lines) {
    }

    /**
     * O que {@code plugin} ainda vai responder em outra thread: as linhas das threads com o nome dele, até
     * {@link #QUIET_MS} sem linha nova (ou {@link #SILENT_MS} sem nenhuma, ou {@link #MAX_MS}). Completa
     * fora da thread do jogo.
     */
    CompletableFuture<List<String>> later(String plugin) {
        Window w = new Window(key(plugin), System.currentTimeMillis());
        windows.add(w);
        try {
            w.tick = timer.scheduleWithFixedDelay(() -> {
                long now = System.currentTimeMillis();
                long last = w.lastAt;
                boolean done = last == 0 ? now - w.openedAt >= SILENT_MS : now - last >= QUIET_MS;
                if (done || now - w.openedAt >= MAX_MS) w.close();
            }, 50, 50, TimeUnit.MILLISECONDS);
        } catch (RuntimeException e) {
            w.close(); // desligando
        }
        return w.result;
    }

    /** Só letras e números, minúsculas: "LuckPerms" casa com "luckperms-command-executor". */
    static String key(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private final class Window {
        final String plugin;
        final long openedAt;
        final List<String> got = new CopyOnWriteArrayList<>();
        final CompletableFuture<List<String>> result = new CompletableFuture<>();
        volatile long lastAt;
        volatile java.util.concurrent.ScheduledFuture<?> tick;

        Window(String plugin, long openedAt) {
            this.plugin = plugin;
            this.openedAt = openedAt;
        }

        void add(String line) {
            if (result.isDone() || got.size() >= 50) return;
            got.add(line);
            lastAt = System.currentTimeMillis();
        }

        void close() {
            windows.remove(this);
            if (tick != null) tick.cancel(false);
            result.complete(List.copyOf(got));
        }
    }

    private final class Appender extends AbstractAppender {
        Appender() {
            super(NAME, null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(LogEvent event) {
            String msg = event.getMessage() == null ? null : event.getMessage().getFormattedMessage();
            if (msg == null) return;
            List<String> got = lines.get();
            if (got != null) {
                if (got.size() < 50) got.add(msg);
                return;
            }
            if (windows.isEmpty()) return;
            String thread = key(event.getThreadName());
            if (thread.isEmpty()) return;
            for (Window w : windows) {
                if (!w.plugin.isEmpty() && thread.contains(w.plugin)) w.add(msg);
            }
        }
    }
}
