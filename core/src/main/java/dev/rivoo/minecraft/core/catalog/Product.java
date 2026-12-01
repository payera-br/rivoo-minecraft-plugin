package dev.rivoo.minecraft.core.catalog;

import dev.rivoo.minecraft.core.J8;

import java.util.List;

/**
 * Produto do catálogo: preço em centavos. {@code commands} fica vazio: os comandos vêm prontos da fila
 * da Rivoo. {@code icon} é o "Ícone" do produto no painel: um item do Minecraft (ex.: diamond_sword)
 * vira o ícone no menu do /comprar; outra coisa (URL, emoji) ou nada usa o item padrão.
 * {@code giftable}: pode ser comprado para outro jogador ({@code /comprar presentear}).
 */
public final class Product {
    private final String sku;
    private final String name;
    private final int price;
    private final List<String> commands;
    private final String icon;
    /** Quantos itens o ícone mostra no menu do /comprar (1–64). */
    private final int iconAmount;
    /** O ícone com o brilho de encantamento. */
    private final boolean iconGlint;
    private final boolean giftable;

    public Product(String sku, String name, int price, List<String> commands, String icon, boolean giftable) {
        this(sku, name, price, commands, icon, giftable, 1, false);
    }

    public Product(String sku, String name, int price, List<String> commands, String icon, boolean giftable,
                   int iconAmount, boolean iconGlint) {
        this.iconAmount = Math.max(1, Math.min(64, iconAmount));
        this.iconGlint = iconGlint;
        commands = J8.copyOf(commands);
        this.sku = sku;
        this.name = name;
        this.price = price;
        this.commands = commands;
        this.icon = icon;
        this.giftable = giftable;
    }

    public String sku() {
        return sku;
    }

    public String name() {
        return name;
    }

    public int price() {
        return price;
    }

    public List<String> commands() {
        return commands;
    }

    public String icon() {
        return icon;
    }

    public int iconAmount() {
        return iconAmount;
    }

    public boolean iconGlint() {
        return iconGlint;
    }

    /** O mesmo produto com outro preço (o total que a Rivoo cobrou no pedido). */
    public Product withPrice(int newPrice) {
        return new Product(sku, name, newPrice, commands, icon, giftable, iconAmount, iconGlint);
    }

    public boolean giftable() {
        return giftable;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof Product)) return false;
        Product o = (Product) other;
        return java.util.Objects.equals(sku, o.sku) && java.util.Objects.equals(name, o.name) && price == o.price && java.util.Objects.equals(commands, o.commands) && java.util.Objects.equals(icon, o.icon) && giftable == o.giftable;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(sku, name, price, commands, icon, giftable);
    }

    @Override
    public String toString() {
        return "Product[" + "sku=" + sku + ", " + "name=" + name + ", " + "price=" + price + ", " + "commands=" + commands + ", " + "icon=" + icon + ", " + "giftable=" + giftable + "]";
    }

    

    public Product(String sku, String name, int price, List<String> commands, String icon) {
        this(sku, name, price, commands, icon, false);
    }

    public Product(String sku, String name, int price, List<String> commands) {
        this(sku, name, price, commands, null);
    }

    /** Compra de um SKU que saiu do catálogo: mostra o sku como nome, sem quebrar. */
    public static Product fallback(String sku, int amount) {
        return new Product(sku, sku, amount, J8.list());
    }
}
