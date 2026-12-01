package dev.rivoo.minecraft.paper;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Lê o que o console recebe enquanto um comando de entrega roda. Um comando de plugin rodado pelo
 * console responde no log ("Error: Player not found."): um appender no logger raiz guarda as linhas
 * que a própria thread do jogo registra durante o comando, e só elas. O raiz do servidor é síncrono
 * (o Async fica atrás dele), então a resposta chega antes do comando terminar. Resposta que chega
 * depois (plugin que trabalha em outra thread, como o LuckPerms) não é lida.
 */
final class ConsoleCapture {
    private static final String NAME = "RivooCommandReplies";

    private final ThreadLocal<List<String>> lines = new ThreadLocal<>();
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

    private final class Appender extends AbstractAppender {
        Appender() {
            super(NAME, null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(LogEvent event) {
            List<String> got = lines.get();
            if (got == null || got.size() >= 50) return;
            String msg = event.getMessage() == null ? null : event.getMessage().getFormattedMessage();
            if (msg != null) got.add(msg);
        }
    }
}
