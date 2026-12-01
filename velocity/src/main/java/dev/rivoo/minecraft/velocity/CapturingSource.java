package dev.rivoo.minecraft.velocity;

import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.permission.Tristate;
import dev.rivoo.minecraft.core.platform.ReplyCollector;
import net.kyori.adventure.audience.MessageType;
import net.kyori.adventure.identity.Identity;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/**
 * O console do proxy, para um comando de entrega só: tudo que o comando responde (também depois, em
 * outra thread, como o LuckPerms) fica guardado para o resultado e segue para o console de verdade.
 * É um ConsoleCommandSource: os plugins o tratam como o console (permissão total).
 */
final class CapturingSource implements ConsoleCommandSource {
    final ReplyCollector replies = new ReplyCollector();
    private final ConsoleCommandSource console;

    CapturingSource(ConsoleCommandSource console) {
        this.console = console;
    }

    @Override
    public Tristate getPermissionValue(String permission) {
        return Tristate.TRUE;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void sendMessage(Identity source, Component message, MessageType type) {
        replies.add(LegacyComponentSerializer.legacySection().serialize(message));
        console.sendMessage(message);
    }

    @Override
    public void sendMessage(Component message) {
        replies.add(LegacyComponentSerializer.legacySection().serialize(message));
        console.sendMessage(message);
    }
}
