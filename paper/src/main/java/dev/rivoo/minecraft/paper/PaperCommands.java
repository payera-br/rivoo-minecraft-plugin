package dev.rivoo.minecraft.paper;

import dev.rivoo.minecraft.core.platform.CommandRunner;
import dev.rivoo.minecraft.core.platform.Replies;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Roda os comandos de entrega e lê a resposta. Comando do próprio Minecraft (give, effect, tp…) roda
 * por um remetente que devolve a resposta: o jogo manda os erros em vermelho ("No player was found",
 * "Unknown item"). Comando de plugin (LuckPerms, Essentials, inclusive um que substitui o give) roda
 * pelo console, como sempre (alguns só aceitam o console), e a resposta é lida do log enquanto ele
 * roda ({@link ConsoleCapture}). Uma resposta que é erro vira falha de entrega em vez de "entregue";
 * a resposta inteira vai para o painel junto com o resultado.
 */
final class PaperCommands implements CommandRunner {
    private static final int OUTPUT_MAX = 2000;

    private final Server server;
    private final ConsoleCapture console;

    PaperCommands(Server server, ConsoleCapture console) {
        this.server = server;
        this.console = console;
    }

    @Override
    public Outcome run(String command) {
        List<Component> feedback = new ArrayList<>();
        CommandSender capturing = isVanilla(command) ? capturing(feedback) : null;
        if (capturing == null) return viaConsole(command);
        if (!server.dispatchCommand(capturing, command)) return Outcome.failed(unknown(command), null);
        // Só o que chegou durante o comando: a resposta do Minecraft é síncrona.
        List<String> lines = new ArrayList<>();
        String error = null;
        for (Component c : List.copyOf(feedback)) {
            String text = PlainTextComponentSerializer.plainText().serialize(c);
            lines.add(text);
            if (error == null && NamedTextColor.RED.equals(c.color())) error = firstLine(text);
        }
        String output = cut(Replies.join(lines));
        return error == null ? Outcome.ok(output) : Outcome.failed("O jogo respondeu: " + error, output);
    }

    private Outcome viaConsole(String command) {
        if (console == null) {
            return server.dispatchCommand(server.getConsoleSender(), command) ? Outcome.ok(null) : Outcome.failed(unknown(command), null);
        }
        ConsoleCapture.Captured<Boolean> r = console.during(() -> server.dispatchCommand(server.getConsoleSender(), command));
        String output = cut(Replies.join(r.lines()));
        if (!r.value()) return Outcome.failed(unknown(command), output);
        String error = Replies.errorIn(r.lines());
        return error == null ? Outcome.ok(output) : Outcome.failed("O servidor respondeu: " + firstLine(error), output);
    }

    private CommandSender capturing(List<Component> feedback) {
        try {
            return server.createCommandSender(feedback::add);
        } catch (NoSuchMethodError | UnsupportedOperationException e) {
            return null; // servidor sem esse recurso: console
        }
    }

    private boolean isVanilla(String command) {
        String label = command.strip().split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        if (label.startsWith("minecraft:")) return true;
        Command c = server.getCommandMap().getCommand(label);
        return c != null && c.getClass().getSimpleName().equals("VanillaCommandWrapper");
    }

    private static String unknown(String command) {
        return "O servidor não reconheceu o comando: " + command;
    }

    private static String firstLine(String s) {
        String line = s.strip().split("\\R", 2)[0];
        return line.length() > 280 ? line.substring(0, 280) : line;
    }

    private static String cut(String s) {
        return s.length() > OUTPUT_MAX ? s.substring(0, OUTPUT_MAX) : s;
    }
}
