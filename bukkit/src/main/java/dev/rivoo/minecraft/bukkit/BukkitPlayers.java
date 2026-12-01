package dev.rivoo.minecraft.bukkit;

import dev.rivoo.minecraft.core.api.OnlinePlayer;
import dev.rivoo.minecraft.core.platform.Players;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

final class BukkitPlayers implements Players {
    private final Server server;

    BukkitPlayers(Server server) {
        this.server = server;
    }

    @Override
    public boolean isOnline(UUID player) {
        return server.getPlayer(player) != null;
    }

    @Override
    public Optional<String> name(UUID player) {
        Player online = server.getPlayer(player);
        if (online != null) return Optional.of(online.getName());
        return Optional.ofNullable(server.getOfflinePlayer(player).getName());
    }

    @Override
    public Optional<UUID> onlineByName(String name) {
        Player online = server.getPlayerExact(name);
        return online == null ? Optional.<UUID>empty() : Optional.of(online.getUniqueId());
    }

    /** Inventário principal (36): sem armadura nem mão secundária. */
    @Override
    public int freeSlots(UUID player) {
        Player online = server.getPlayer(player);
        return online == null ? 0 : free(online);
    }

    private static int free(Player p) {
        int free = 0;
        ItemStack[] items = Compat.storage(p);
        for (int i = 0; i < Math.min(36, items.length); i++) {
            if (Compat.isAir(items[i])) free++;
        }
        return free;
    }

    @Override
    public List<OnlinePlayer> online() {
        List<OnlinePlayer> all = new ArrayList<>();
        for (Player p : server.getOnlinePlayers()) all.add(new OnlinePlayer(p.getUniqueId(), p.getName(), free(p)));
        return all;
    }

    @Override
    public void message(UUID player, String text) {
        Player online = server.getPlayer(player);
        if (online != null) online.sendMessage(text);
    }
}
