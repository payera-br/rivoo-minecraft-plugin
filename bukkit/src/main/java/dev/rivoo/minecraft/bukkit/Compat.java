package dev.rivoo.minecraft.bukkit;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.map.MapView;

import java.lang.reflect.Method;

/**
 * O que mudou de assinatura entre o 1.8.8 e as versões novas, resolvido por reflexão uma vez: id do
 * mapa (short até 1.12, int depois), o item do mapa (MAP com dano até 1.12, FILLED_MAP com MapMeta
 * depois), títulos, mão secundária e inventário principal (1.9+).
 */
final class Compat {
    private Compat() {
    }

    /** FILLED_MAP existe a partir do 1.13; antes, MAP é o mapa preenchido (o id vai no dano do item). */
    static final Material FILLED_MAP = material("FILLED_MAP", "MAP");
    static final boolean FLAT = Material.getMaterial("FILLED_MAP") != null;

    private static final Method MAP_GET_ID = method(MapView.class, "getId");
    private static final Method GET_MAP_INT = method(Bukkit.class, "getMap", int.class);
    private static final Method GET_MAP_SHORT = method(Bukkit.class, "getMap", short.class);
    private static final Class<?> MAP_META = clazz("org.bukkit.inventory.meta.MapMeta");
    private static final Method SET_MAP_VIEW = MAP_META == null ? null : method(MAP_META, "setMapView", MapView.class);
    private static final Method SET_MAP_ID = MAP_META == null ? null : method(MAP_META, "setMapId", int.class);
    private static final Method GET_MAP_ID = MAP_META == null ? null : method(MAP_META, "getMapId");
    private static final Method HAS_MAP_ID = MAP_META == null ? null : method(MAP_META, "hasMapId");
    private static final Method GET_MAP_VIEW = MAP_META == null ? null : method(MAP_META, "getMapView");
    private static final Method TITLE_5 = method(Player.class, "sendTitle", String.class, String.class, int.class, int.class, int.class);
    private static final Method TITLE_2 = method(Player.class, "sendTitle", String.class, String.class);
    private static final Method OFF_HAND = method(PlayerInventory.class, "getItemInOffHand");
    private static final Method STORAGE = method(PlayerInventory.class, "getStorageContents");

    static Material material(String... names) {
        for (String n : names) {
            Material m = Material.getMaterial(n);
            if (m != null) return m;
        }
        return Material.PAPER;
    }

    static Class<?> clazz(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
    }

    static Method method(Class<?> type, String name, Class<?>... params) {
        try {
            return type.getMethod(name, params);
        } catch (NoSuchMethodException | LinkageError e) {
            return null;
        }
    }

    static Object call(Method m, Object target, Object... args) {
        try {
            return m.invoke(target, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(m.getName() + ": " + e.getCause(), e);
        }
    }

    static int mapId(MapView view) {
        return ((Number) call(MAP_GET_ID, view)).intValue();
    }

    static MapView getMap(int id) {
        if (GET_MAP_INT != null) return (MapView) call(GET_MAP_INT, null, id);
        if (GET_MAP_SHORT != null) return (MapView) call(GET_MAP_SHORT, null, (short) id);
        return null;
    }

    /** O item do mapa: MAP com o id no dano (até 1.12) ou FILLED_MAP com o MapView no meta (1.13+). */
    @SuppressWarnings("deprecation")
    static ItemStack mapItem(MapView view) {
        int id = mapId(view);
        if (!FLAT) return new ItemStack(FILLED_MAP, 1, (short) id);
        ItemStack item = new ItemStack(FILLED_MAP);
        ItemMeta meta = item.getItemMeta();
        if (SET_MAP_VIEW != null) call(SET_MAP_VIEW, meta, view);
        else if (SET_MAP_ID != null) call(SET_MAP_ID, meta, id);
        item.setItemMeta(meta);
        return item;
    }

    /** Id do mapa do item, ou -1 se não for um mapa preenchido. */
    @SuppressWarnings("deprecation")
    static int mapIdOf(ItemStack item) {
        if (item == null || item.getType() != FILLED_MAP) return -1;
        if (!FLAT) return item.getDurability();
        if (!item.hasItemMeta()) return -1;
        ItemMeta meta = item.getItemMeta();
        if (MAP_META == null || !MAP_META.isInstance(meta)) return -1;
        if (HAS_MAP_ID != null && !(Boolean) call(HAS_MAP_ID, meta)) return -1;
        if (GET_MAP_ID != null) return ((Number) call(GET_MAP_ID, meta)).intValue();
        if (GET_MAP_VIEW != null) {
            MapView v = (MapView) call(GET_MAP_VIEW, meta);
            return v == null ? -1 : mapId(v);
        }
        return -1;
    }

    @SuppressWarnings("deprecation")
    static void title(Player player, String title, String subtitle) {
        try {
            if (TITLE_5 != null) call(TITLE_5, player, title, subtitle, 4, 60, 12);
            else if (TITLE_2 != null) call(TITLE_2, player, title, subtitle);
        } catch (RuntimeException e) {
            // cosmético
        }
    }

    static ItemStack offHand(Player player) {
        return OFF_HAND == null ? null : (ItemStack) call(OFF_HAND, player.getInventory());
    }

    /** Inventário principal (36): sem armadura nem mão secundária. No 1.8 é o getContents(). */
    static ItemStack[] storage(Player player) {
        if (STORAGE != null) return (ItemStack[]) call(STORAGE, player.getInventory());
        return player.getInventory().getContents();
    }

    static boolean isAir(ItemStack item) {
        return item == null || item.getType() == Material.AIR || item.getType().name().endsWith("_AIR");
    }

    @SuppressWarnings("deprecation")
    static ItemStack inHand(Player player) {
        return player.getItemInHand();
    }

    @SuppressWarnings("deprecation")
    static void setInHand(Player player, ItemStack item) {
        player.setItemInHand(item);
    }
}
