package dev.rivoo.minecraft.core.api;

import dev.rivoo.minecraft.core.J8;

import java.util.List;
import java.util.UUID;

/**
 * Uma consulta da fila: os comandos que dá para executar agora e, à parte, quem está online mas tem
 * comando esperando espaço livre no inventário (o plugin pede para liberar).
 */
public final class CommandPage {
    private final List<CommandRun> runs;
    private final boolean hasMore;
    private final List<SlotWait> needSlots;

    public CommandPage(List<CommandRun> runs, boolean hasMore, List<SlotWait> needSlots) {
        this.runs = runs;
        this.hasMore = hasMore;
        this.needSlots = needSlots;
    }

    public List<CommandRun> runs() {
        return runs;
    }

    public boolean hasMore() {
        return hasMore;
    }

    public List<SlotWait> needSlots() {
        return needSlots;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof CommandPage)) return false;
        CommandPage o = (CommandPage) other;
        return java.util.Objects.equals(runs, o.runs) && hasMore == o.hasMore && java.util.Objects.equals(needSlots, o.needSlots);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(runs, hasMore, needSlots);
    }

    @Override
    public String toString() {
        return "CommandPage[" + "runs=" + runs + ", " + "hasMore=" + hasMore + ", " + "needSlots=" + needSlots + "]";
    }

    public CommandPage(List<CommandRun> runs, boolean hasMore) {
        this(runs, hasMore, J8.list());
    }

    /** Jogador (UUID ou nick) com comando esperando {@code requiredSlots} espaços livres. */
    public static final class SlotWait {
        private final UUID uuid;
        private final String name;
        private final int requiredSlots;

        public SlotWait(UUID uuid, String name, int requiredSlots) {
            this.uuid = uuid;
            this.name = name;
            this.requiredSlots = requiredSlots;
        }

        public UUID uuid() {
            return uuid;
        }

        public String name() {
            return name;
        }

        public int requiredSlots() {
            return requiredSlots;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof SlotWait)) return false;
            SlotWait o = (SlotWait) other;
            return java.util.Objects.equals(uuid, o.uuid) && java.util.Objects.equals(name, o.name) && requiredSlots == o.requiredSlots;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(uuid, name, requiredSlots);
        }

        @Override
        public String toString() {
            return "SlotWait[" + "uuid=" + uuid + ", " + "name=" + name + ", " + "requiredSlots=" + requiredSlots + "]";
        }
    }
}
