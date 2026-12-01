package dev.rivoo.minecraft.bukkit;

import org.bukkit.Bukkit;

/** Que servidor é este: vai para o painel (heartbeat) e escolhe a implementação. */
public final class Platform {
    private Platform() {
    }

    /** "folia", "purpur", "paper", "spigot" ou "bukkit". */
    public static String name() {
        if (has("io.papermc.paper.threadedregions.RegionizedServer")) return "folia";
        if (has("org.purpurmc.purpur.PurpurConfig")) return "purpur";
        if (has("com.destroystokyo.paper.PaperConfig") || has("io.papermc.paper.configuration.Configuration")) return "paper";
        if (has("org.spigotmc.SpigotConfig")) return "spigot";
        return "bukkit";
    }

    /** Versão do Java em que o servidor roda (8, 11, 17, 21…). */
    public static int java() {
        String v = System.getProperty("java.specification.version", "1.8");
        try {
            return v.startsWith("1.") ? Integer.parseInt(v.substring(2)) : Integer.parseInt(v.split("\\.")[0]);
        } catch (NumberFormatException e) {
            return 8;
        }
    }

    /**
     * O Paper novo em Java 21, com tudo o que a implementação do módulo paper usa (Adventure no jogador,
     * o remetente que devolve a resposta dos comandos do jogo, os nomes novos de partícula e os
     * agendadores de região): a implementação completa. O resto usa a deste módulo.
     */
    public static boolean modernPaper() {
        if (java() < 21) return false;
        try {
            Class<?> player = Class.forName("org.bukkit.entity.Player");
            Class<?> audience = Class.forName("net.kyori.adventure.audience.Audience");
            if (!audience.isAssignableFrom(player)) return false;
            Bukkit.getServer().getClass().getMethod("createCommandSender", java.util.function.Consumer.class);
            // 1.20.5+: o que a implementação do Paper usa (brilho no mapa, partículas com os nomes novos).
            Class.forName("org.bukkit.inventory.meta.ItemMeta").getMethod("setEnchantmentGlintOverride", Boolean.class);
            Class.forName("org.bukkit.Particle").getField("HAPPY_VILLAGER");
            // Os agendadores de região como a implementação do Paper os usa (não há no 1.20.6).
            Bukkit.class.getMethod("isGlobalTickThread");
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            return false;
        }
    }

    public static String describe() {
        return name() + " " + LegacyRivoo.minecraftVersion() + ", Java " + java();
    }

    private static boolean has(String type) {
        try {
            Class.forName(type);
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }
}
