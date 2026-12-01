package dev.rivoo.minecraft.core.api;

/** Compra esperando entrega para um jogador ({@code GET /v1/agent/pending}). */
public final class Pending {
    private final String product;
    private final int requiredSlots;

    public Pending(String product, int requiredSlots) {
        this.product = product;
        this.requiredSlots = requiredSlots;
    }

    public String product() {
        return product;
    }

    public int requiredSlots() {
        return requiredSlots;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof Pending)) return false;
        Pending o = (Pending) other;
        return java.util.Objects.equals(product, o.product) && requiredSlots == o.requiredSlots;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(product, requiredSlots);
    }

    @Override
    public String toString() {
        return "Pending[" + "product=" + product + ", " + "requiredSlots=" + requiredSlots + "]";
    }
}
