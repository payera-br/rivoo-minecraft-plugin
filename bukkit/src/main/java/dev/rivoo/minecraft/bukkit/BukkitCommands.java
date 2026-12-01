package dev.rivoo.minecraft.bukkit;

import dev.rivoo.minecraft.core.platform.CommandRunner;
import dev.rivoo.minecraft.core.platform.Replies;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.command.SimpleCommandMap;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Roda os comandos de entrega pelo console e lê a resposta no log ({@link ConsoleCapture}): o que o
 * Minecraft e os plugins respondem ao console sai no log, na thread do jogo, durante o comando. Uma
 * resposta que é erro ("That player cannot be found", "Error: Player not found.") vira falha de entrega.
 * Plugin que responde depois em outra thread (o LuckPerms) também é lido, antes do ack.
 */
final class BukkitCommands implements CommandRunner {
    private static final int OUTPUT_MAX = 2000;

    private final Server server;
    private final ConsoleCapture console;
    private final Method commandMap;

    BukkitCommands(Server server, ConsoleCapture console) {
        this.server = server;
        this.console = console;
        this.commandMap = Compat.method(server.getClass(), "getCommandMap");
    }

    @Override
    public Outcome run(String command) {
        if (console == null) {
            return server.dispatchCommand(server.getConsoleSender(), command) ? Outcome.ok(null) : Outcome.failed(unknown(command), null);
        }
        String plugin = replier(command);
        ConsoleCapture.Captured<Boolean> r = console.during(() -> server.dispatchCommand(server.getConsoleSender(), command));
        if (!r.value()) return Outcome.failed(unknown(command), cut(Replies.join(r.lines())));
        if (console.async) {
            // Log assíncrono: a resposta (do jogo ou do plugin) chega logo depois; o ack espera por ela.
            CompletableFuture<List<String>> main = console.drained(r);
            CompletableFuture<List<String>> other = plugin == null
                    ? CompletableFuture.completedFuture(new ArrayList<String>()) : console.later(plugin);
            return Outcome.later(Outcome.ok(null), main.thenCombine(other, (a, b) -> {
                List<String> all = new ArrayList<>(a);
                for (String line : b) if (!all.contains(line)) all.add(line);
                return read(all);
            }));
        }
        Outcome now = read(r.lines());
        if (plugin == null || !Replies.join(r.lines()).isEmpty()) return now;
        CompletableFuture<Outcome> late = console.later(plugin).thenApply(lines -> {
            List<String> all = new ArrayList<>(r.lines());
            all.addAll(lines);
            return read(all);
        });
        return Outcome.later(now, late);
    }

    private static Outcome read(List<String> lines) {
        String output = cut(Replies.join(lines));
        String error = Replies.errorIn(lines);
        return error == null ? Outcome.ok(output) : Outcome.failed("O servidor respondeu: " + firstLine(error), output);
    }

    /** O plugin dono do comando (o que pode responder depois), ou null para comando do jogo. */
    @Override
    public String replier(String command) {
        if (console == null || commandMap == null) return null;
        try {
            SimpleCommandMap map = (SimpleCommandMap) Compat.call(commandMap, server);
            Command c = map.getCommand(label(command));
            return c instanceof PluginIdentifiableCommand ? ((PluginIdentifiableCommand) c).getPlugin().getName() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String label(String command) {
        return command.trim().split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
    }

    private static String unknown(String command) {
        return "O servidor não reconheceu o comando: " + command;
    }

    private static String firstLine(String s) {
        String line = s.trim().split("\\r?\\n", 2)[0];
        return line.length() > 280 ? line.substring(0, 280) : line;
    }

    private static String cut(String s) {
        return s.length() > OUTPUT_MAX ? s.substring(0, OUTPUT_MAX) : s;
    }
}
