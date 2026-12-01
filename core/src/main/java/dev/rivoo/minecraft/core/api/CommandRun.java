package dev.rivoo.minecraft.core.api;

import java.util.UUID;

/**
 * Comando pronto da fila da conexão ({@code GET /v1/agent/commands}), já com {player}/{uuid} trocados.
 *
 * @param recipientUuid UUID do jogador; null quando o pedido só tem o nick (loja web) ou não tem jogador.
 * @param recipientName nick do jogador; null quando o comando não é de ninguém (ex.: enviado pelo painel).
 * @param requiredSlots espaços livres no inventário antes de executar (0 = não exige).
 * @param product nome do item da compra/renovação; null em remoções, comandos do painel e APIs antigas.
 */
public final class CommandRun {
    private final String id;
    private final String command;
    private final UUID recipientUuid;
    private final String recipientName;
    private final boolean requireOnline;
    private final int requiredSlots;
    private final String product;

    public CommandRun(String id, String command, UUID recipientUuid, String recipientName, boolean requireOnline, int requiredSlots, String product) {
        this.id = id;
        this.command = command;
        this.recipientUuid = recipientUuid;
        this.recipientName = recipientName;
        this.requireOnline = requireOnline;
        this.requiredSlots = requiredSlots;
        this.product = product;
    }

    public String id() {
        return id;
    }

    public String command() {
        return command;
    }

    public UUID recipientUuid() {
        return recipientUuid;
    }

    public String recipientName() {
        return recipientName;
    }

    public boolean requireOnline() {
        return requireOnline;
    }

    public int requiredSlots() {
        return requiredSlots;
    }

    public String product() {
        return product;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof CommandRun)) return false;
        CommandRun o = (CommandRun) other;
        return java.util.Objects.equals(id, o.id) && java.util.Objects.equals(command, o.command) && java.util.Objects.equals(recipientUuid, o.recipientUuid) && java.util.Objects.equals(recipientName, o.recipientName) && requireOnline == o.requireOnline && requiredSlots == o.requiredSlots && java.util.Objects.equals(product, o.product);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(id, command, recipientUuid, recipientName, requireOnline, requiredSlots, product);
    }

    @Override
    public String toString() {
        return "CommandRun[" + "id=" + id + ", " + "command=" + command + ", " + "recipientUuid=" + recipientUuid + ", " + "recipientName=" + recipientName + ", " + "requireOnline=" + requireOnline + ", " + "requiredSlots=" + requiredSlots + ", " + "product=" + product + "]";
    }

    public CommandRun(String id, String command, UUID recipientUuid, String recipientName,
                      boolean requireOnline, int requiredSlots) {
        this(id, command, recipientUuid, recipientName, requireOnline, requiredSlots, null);
    }

    public boolean hasRecipient() {
        return recipientUuid != null || recipientName != null;
    }
}
