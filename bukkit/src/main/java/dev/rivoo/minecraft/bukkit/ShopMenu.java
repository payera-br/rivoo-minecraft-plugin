package dev.rivoo.minecraft.bukkit;

import dev.rivoo.minecraft.core.Money;
import dev.rivoo.minecraft.core.catalog.Catalog;
import dev.rivoo.minecraft.core.catalog.Product;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Menu do /comprar: um baú com os produtos (até 54). Clicar compra pelo mesmo caminho do /comprar. */
final class ShopMenu implements Listener {
    static final int MAX = 54;

    static final class Holder implements InventoryHolder {
        final Map<Integer, String> skus = new HashMap<>();
        String giftTo;
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    boolean open(Player player, Catalog catalog, String giftTo) {
        List<Product> products = new ArrayList<>();
        for (Product p : catalog.all()) {
            if ((giftTo == null || p.giftable()) && products.size() < MAX) products.add(p);
        }
        if (products.isEmpty()) return false;
        Holder holder = new Holder();
        holder.giftTo = giftTo;
        int size = Math.min(MAX, ((products.size() + 8) / 9) * 9);
        // Título até 32 caracteres no 1.8.
        String title = giftTo == null ? "Loja" : "Presente para " + giftTo;
        Inventory inv = Bukkit.createInventory(holder, size, title.length() > 32 ? title.substring(0, 32) : title);
        holder.inventory = inv;
        for (int slot = 0; slot < products.size(); slot++) {
            Product p = products.get(slot);
            inv.setItem(slot, item(p, giftTo != null));
            holder.skus.put(slot, p.sku());
        }
        player.openInventory(inv);
        return true;
    }

    static ItemStack item(Product p, boolean gift) {
        String icon = legacyName(p.icon());
        ItemStack stack = new ItemStack(material(icon), p.iconAmount(), dataOf(p.icon()));
        ItemMeta meta = stack.getItemMeta();
        if (p.iconGlint()) glint(meta);
        meta.setDisplayName(ChatColor.GOLD + p.name());
        meta.setLore(Arrays.asList(ChatColor.GREEN + Money.format(p.price()),
                ChatColor.GRAY + (gift ? "Clique para presentear com Pix" : "Clique para comprar com Pix")));
        stack.setItemMeta(meta);
        return stack;
    }

    /**
     * O painel e a sugestão automática usam os nomes de hoje; antes do 1.13 alguns itens tinham
     * outro nome (e a cabeça de jogador era SKULL_ITEM com dano 3).
     */
    private static final Map<String, String> LEGACY = new HashMap<>();
    static {
        LEGACY.put("player_head", "skull_item");
        LEGACY.put("experience_bottle", "exp_bottle");
        LEGACY.put("grass_block", "grass");
        LEGACY.put("spawner", "mob_spawner");
        LEGACY.put("totem_of_undying", "totem");
        LEGACY.put("ender_eye", "eye_of_ender");
        LEGACY.put("firework_rocket", "firework");
        LEGACY.put("golden_sword", "gold_sword");
        LEGACY.put("golden_helmet", "gold_helmet");
        LEGACY.put("crafting_table", "workbench");
        LEGACY.put("enchanting_table", "enchantment_table");
        LEGACY.put("oak_planks", "wood");
        LEGACY.put("filled_map", "map");
        LEGACY.put("map", "empty_map");
    }

    static String legacyName(String icon) {
        if (icon == null || Compat.FLAT) return icon;
        String name = icon.trim().toLowerCase(Locale.ROOT);
        if (name.startsWith("minecraft:")) name = name.substring("minecraft:".length());
        String old = LEGACY.get(name);
        return old != null ? old : name;
    }

    /** O dano que escolhe a variante no 1.8–1.12: cabeça de jogador é a 3. */
    @SuppressWarnings("deprecation")
    static short dataOf(String icon) {
        return !Compat.FLAT && icon != null && icon.trim().toLowerCase(Locale.ROOT).endsWith("player_head") ? (short) 3 : (short) 0;
    }

    /** Brilho de encantamento: o método do 1.20.5+ quando existe; antes, um encantamento escondido. */
    private static final java.lang.reflect.Method GLINT =
            Compat.method(ItemMeta.class, "setEnchantmentGlintOverride", Boolean.class);

    static void glint(ItemMeta meta) {
        try {
            if (GLINT != null) {
                Compat.call(GLINT, meta, Boolean.TRUE);
                return;
            }
            org.bukkit.enchantments.Enchantment any = org.bukkit.enchantments.Enchantment.getByName("DURABILITY");
            if (any == null) any = org.bukkit.enchantments.Enchantment.getByName("UNBREAKING");
            if (any == null) return;
            meta.addEnchant(any, 1, true);
            meta.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ENCHANTS);
        } catch (RuntimeException | LinkageError e) {
            // cosmético
        }
    }

    /** "diamond_sword" ou "minecraft:diamond_sword" (nomes de cada versão); inválido → papel. */
    static Material material(String icon) {
        if (icon == null || icon.trim().isEmpty()) return Material.PAPER;
        String name = icon.trim().toLowerCase(Locale.ROOT);
        if (name.startsWith("minecraft:")) name = name.substring("minecraft:".length());
        Material m = Material.matchMaterial(name);
        if (m == null || m == Material.AIR || m.name().endsWith("_AIR")) return Material.PAPER;
        return m;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder)) return;
        Holder holder = (Holder) event.getView().getTopInventory().getHolder();
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        if (event.getRawSlot() < 0 || event.getRawSlot() >= event.getView().getTopInventory().getSize()) return;
        String sku = holder.skus.get(event.getSlot());
        if (sku == null) return;
        player.closeInventory();
        player.performCommand(holder.giftTo == null ? "comprar " + sku : "comprar presentear " + holder.giftTo + " " + sku);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) event.setCancelled(true);
    }
}
