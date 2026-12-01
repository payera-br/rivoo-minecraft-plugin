package dev.rivoo.minecraft.bungee;

import dev.rivoo.minecraft.core.platform.ReplyCollector;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.BaseComponent;

import java.util.Collection;
import java.util.Collections;

/**
 * O console do proxy, para um comando de entrega só: tudo o que o comando responde (também depois,
 * em outra thread, como o LuckPerms) fica guardado para o resultado e segue para o console de verdade.
 * Não é um jogador: os plugins o tratam como o console.
 */
final class CapturingSender implements CommandSender {
    final ReplyCollector replies = new ReplyCollector();
    private final CommandSender console;

    CapturingSender(CommandSender console) {
        this.console = console;
    }

    @Override
    public String getName() {
        return console.getName();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void sendMessage(String message) {
        replies.add(message);
        console.sendMessage(message);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void sendMessages(String... messages) {
        for (String m : messages) sendMessage(m);
    }

    @Override
    public void sendMessage(BaseComponent... message) {
        replies.add(BaseComponent.toLegacyText(message));
        console.sendMessage(message);
    }

    @Override
    public void sendMessage(BaseComponent message) {
        replies.add(message.toLegacyText());
        console.sendMessage(message);
    }

    @Override
    public Collection<String> getGroups() {
        return console.getGroups();
    }

    @Override
    public void addGroups(String... groups) {
    }

    @Override
    public void removeGroups(String... groups) {
    }

    @Override
    public boolean hasPermission(String permission) {
        return true;
    }

    @Override
    public void setPermission(String permission, boolean value) {
    }

    @Override
    public Collection<String> getPermissions() {
        return Collections.emptyList();
    }
}
