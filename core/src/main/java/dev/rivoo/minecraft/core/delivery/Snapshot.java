package dev.rivoo.minecraft.core.delivery;

import dev.rivoo.minecraft.core.purchase.Purchase;

import java.util.List;

/** @param catalogLoaded false até a primeira carga do catálogo da Rivoo. */
public final class Snapshot {
    private final boolean catalogLoaded;
    private final int products;
    private final List<Purchase> pending;

    public Snapshot(boolean catalogLoaded, int products, List<Purchase> pending) {
        this.catalogLoaded = catalogLoaded;
        this.products = products;
        this.pending = pending;
    }

    public boolean catalogLoaded() {
        return catalogLoaded;
    }

    public int products() {
        return products;
    }

    public List<Purchase> pending() {
        return pending;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof Snapshot)) return false;
        Snapshot o = (Snapshot) other;
        return catalogLoaded == o.catalogLoaded && products == o.products && java.util.Objects.equals(pending, o.pending);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(catalogLoaded, products, pending);
    }

    @Override
    public String toString() {
        return "Snapshot[" + "catalogLoaded=" + catalogLoaded + ", " + "products=" + products + ", " + "pending=" + pending + "]";
    }
}
