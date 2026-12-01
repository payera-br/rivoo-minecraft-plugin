package dev.rivoo.minecraft.core.api;

import java.util.UUID;

/**
 * Jogador no servidor agora, com os espaços livres do inventário principal. Vai na consulta da fila:
 * a Rivoo só devolve o que dá para executar já.
 */
public final class OnlinePlayer {
    private final UUID uuid;
    private final String name;
    private final int freeSlots;

    public OnlinePlayer(UUID uuid, String name, int freeSlots) {
        this.uuid = uuid;
        this.name = name;
        this.freeSlots = freeSlots;
    }

    public UUID uuid() {
        return uuid;
    }

    public String name() {
        return name;
    }

    public int freeSlots() {
        return freeSlots;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof OnlinePlayer)) return false;
        OnlinePlayer o = (OnlinePlayer) other;
        return java.util.Objects.equals(uuid, o.uuid) && java.util.Objects.equals(name, o.name) && freeSlots == o.freeSlots;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(uuid, name, freeSlots);
    }

    @Override
    public String toString() {
        return "OnlinePlayer[" + "uuid=" + uuid + ", " + "name=" + name + ", " + "freeSlots=" + freeSlots + "]";
    }
}
