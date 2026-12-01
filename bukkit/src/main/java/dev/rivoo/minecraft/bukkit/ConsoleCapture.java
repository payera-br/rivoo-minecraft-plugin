package dev.rivoo.minecraft.bukkit;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;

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
 * <p>
 * Log assíncrono (o Paper 1.12 a 1.16 usa o AsyncLogger): a linha chega ao appender em outra thread,
 * depois do comando. Aí vale a thread e a hora em que a linha foi registrada: tudo da thread do jogo
 * entre o começo e o fim do comando é dele ({@link #drained}).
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
    /** O log do servidor é assíncrono: a resposta é lida pela thread e pela hora de cada linha. */
    final boolean async;
    private final List<Span> spans = new CopyOnWriteArrayList<>();
    /** Fim da última janela (thread do jogo): a próxima começa no milissegundo seguinte. */
    private long lastTo;
    /** Quanto esperar o log assíncrono entregar as linhas de um comando. */
    static final long DRAIN_MS = 250;

    private ConsoleCapture(LoggerContext context) {
        this.context = context;
        boolean a;
        try {
            a = context.getClass().getName().contains("Async")
                    || context.getConfiguration().getRootLogger().getClass().getName().contains("Async");
        } catch (LinkageError | RuntimeException e) {
            a = false;
        }
        this.async = a;
    }

    /** As linhas que a thread {@code thread} registrou entre {@code from} e {@code to} (ms). */
    private static final class Span {
        final String thread;
        final long from;
        volatile long to = Long.MAX_VALUE;
        final List<String> got = new CopyOnWriteArrayList<>();

        Span(String thread, long from) {
            this.thread = thread;
            this.from = from;
        }
    }

    /** Null quando o servidor não usa o log4j-core (aí ninguém lê a resposta, como antes). */
    static ConsoleCapture install() {
        try {
            Object context = LogManager.getContext(false);
            if (!(context instanceof LoggerContext)) return null;
            LoggerContext ctx = (LoggerContext) context;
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
        if (async) {
            // Janelas nunca no mesmo milissegundo: um comando leva menos de 1 ms, e a linha de erro de um
            // não pode cair na janela do vizinho (falha falsa → reenvio → o give rodaria duas vezes).
            long from = System.currentTimeMillis();
            while (from <= lastTo) {
                Thread.yield();
                from = System.currentTimeMillis();
            }
            Span span = new Span(Thread.currentThread().getName(), from);
            spans.add(span);
            try {
                return new Captured<>(run.get(), span.got, span);
            } finally {
                long to = System.currentTimeMillis();
                span.to = to;
                lastTo = to;
            }
        }
        List<String> got = new ArrayList<>();
        lines.set(got);
        try {
            return new Captured<>(run.get(), got, null);
        } finally {
            lines.remove();
        }
    }

    /** Log assíncrono: as linhas do comando, depois de o log entregá-las ({@link #DRAIN_MS}). */
    CompletableFuture<List<String>> drained(Captured<?> c) {
        CompletableFuture<List<String>> out = new CompletableFuture<>();
        Span span = c.span;
        if (span == null) {
            out.complete(new ArrayList<>(c.lines()));
            return out;
        }
        try {
            timer.schedule(() -> {
                spans.remove(span);
                out.complete(new ArrayList<>(span.got));
            }, DRAIN_MS, TimeUnit.MILLISECONDS);
        } catch (RuntimeException e) {
            spans.remove(span);
            out.complete(new ArrayList<>(span.got));
        }
        return out;
    }

    static final class Captured<T> {
        private final T value;
        private final List<String> lines;
        final Span span;

        Captured(T value, List<String> lines, Span span) {
            this.value = value;
            this.lines = lines;
            this.span = span;
        }

        T value() {
            return value;
        }

        List<String> lines() {
            return lines;
        }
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
            result.complete(new ArrayList<>(got));
        }
    }

    private static long timeOf(LogEvent event) {
        try {
            return event.getTimeMillis();
        } catch (LinkageError e) {
            return System.currentTimeMillis();
        }
    }

    private final class Appender extends AbstractAppender {
        Appender() {
            // O construtor de 4 argumentos existe do log4j 2.0 (Spigot 1.8) ao 2.24.
            super(NAME, null, null, true);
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
            if (!spans.isEmpty()) {
                String name = event.getThreadName();
                long at = timeOf(event);
                for (Span sp : spans) {
                    if (sp.thread.equals(name) && at >= sp.from && at <= sp.to && sp.got.size() < 50) sp.got.add(msg);
                }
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
