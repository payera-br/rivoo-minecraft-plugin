package dev.rivoo.minecraft.bukkit;

import dev.rivoo.minecraft.core.catalog.Product;
import dev.rivoo.minecraft.core.connect.EngineHolder;
import dev.rivoo.minecraft.core.delivery.DeliveryEngine;
import dev.rivoo.minecraft.core.purchase.Purchase;
import dev.rivoo.minecraft.core.purchase.PurchaseStore;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.Iterator;
import java.util.Optional;

final class PlayerListener implements Listener {
    private final Plugin plugin;
    private final EngineHolder holder;
    private final PurchaseStore store;
    private final QrMaps maps;
    private final LegacyView view;
    private final MapGuard guard;

    PlayerListener(Plugin plugin, EngineHolder holder, PurchaseStore store, QrMaps maps, LegacyView view, MapGuard guard) {
        this.plugin = plugin;
        this.holder = holder;
        this.store = store;
        this.maps = maps;
        this.view = view;
        this.guard = guard;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        final Player joined = event.getPlayer();
        // No tick seguinte (ele já na lista de online): a fila é consultada na hora, com ele.
        Bukkit.getScheduler().runTask(plugin, () -> {
            Optional<DeliveryEngine> e = holder.engine();
            if (joined.isOnline() && e.isPresent()) e.get().playerJoined();
        });
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!joined.isOnline()) return;
            guard.sweep(joined);
            Optional<DeliveryEngine> e = holder.engine();
            if (e.isPresent()) e.get().announcePending(joined.getUniqueId(), joined.getName());
        }, 40L);
    }

    /** O mapa carrega o QR do Pix de outra pessoa: some dos drops na morte e volta no respawn. */
    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        for (Iterator<ItemStack> it = event.getDrops().iterator(); it.hasNext(); ) {
            if (maps.isPixMap(it.next())) it.remove();
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        final Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            Optional<Purchase> open = store.latestPendingOf(player.getUniqueId());
            if (!open.isPresent()) return;
            Purchase p = open.get();
            maps.removeFrom(player, p.chargeId);
            Optional<DeliveryEngine> e = holder.engine();
            view.giveMap(player, p, e.isPresent() ? e.get().productFor(p) : Product.fallback(p.sku, p.amount));
        });
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (maps.isPixMap(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
            LegacyView.sound(event.getPlayer(), "ENTITY_VILLAGER_NO", "VILLAGER_NO");
            event.getPlayer().sendMessage(ChatColor.GRAY + "O mapa do Pix não pode ser descartado. Ele some sozinho após o pagamento.");
        }
    }
}
