package dev.rivoo.minecraft.bukkit;

import dev.rivoo.minecraft.core.purchase.Purchase;
import dev.rivoo.minecraft.core.purchase.PurchaseStore;
import dev.rivoo.minecraft.core.purchase.State;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.Optional;

/**
 * O mapa de Pix não sai do inventário do comprador; o que escapar é removido na varredura. Só o
 * comprador vê o QR (QrRenderer). Mesmas regras do Paper, com os eventos que existem desde o 1.8.
 */
final class MapGuard implements Listener {
    private final QrMaps maps;
    private final PurchaseStore store;

    MapGuard(QrMaps maps, PurchaseStore store) {
        this.maps = maps;
        this.store = store;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player player = (Player) e.getWhoClicked();
        PlayerInventory inv = player.getInventory();
        boolean involved = maps.isPixMap(e.getCurrentItem()) || maps.isPixMap(e.getCursor())
                || (e.getClick() == ClickType.NUMBER_KEY && e.getHotbarButton() >= 0 && maps.isPixMap(inv.getItem(e.getHotbarButton())))
                || ("SWAP_OFFHAND".equals(e.getClick().name()) && maps.isPixMap(Compat.offHand(player)));
        if (!involved) return;
        if (isBundle(e.getCurrentItem()) || isBundle(e.getCursor())) {
            e.setCancelled(true);
            return;
        }
        InventoryType top = e.getView().getTopInventory().getType();
        if (top != InventoryType.CRAFTING || (e.getRawSlot() >= 0 && e.getRawSlot() <= 4)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (!maps.isPixMap(e.getOldCursor())) return;
        int topSize = e.getView().getTopInventory().getSize();
        for (int slot : e.getRawSlots()) {
            if (slot < topSize) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        if (holdsMap(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteractAt(PlayerInteractAtEntityEvent e) {
        if (holdsMap(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        if (maps.isPixMap(e.getPlayerItem())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareCraft(PrepareItemCraftEvent e) {
        for (ItemStack it : e.getInventory().getMatrix()) {
            if (maps.isPixMap(it)) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    private boolean holdsMap(Player p) {
        return maps.isPixMap(Compat.inHand(p)) || maps.isPixMap(Compat.offHand(p));
    }

    /** Remove mapas de Pix que não são de uma compra PENDING deste jogador. */
    void sweep(Player player) {
        PlayerInventory inv = player.getInventory();
        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length; i++) {
            if (!ownedOpen(player, contents[i])) inv.setItem(i, null);
        }
        if (!ownedOpen(player, player.getItemOnCursor())) player.setItemOnCursor(null);
    }

    void sweepOnline(Server server) {
        for (Player p : server.getOnlinePlayers()) sweep(p);
    }

    private boolean ownedOpen(Player player, ItemStack item) {
        Optional<String> id = maps.chargeIdOf(item);
        if (!id.isPresent()) return true;
        Optional<Purchase> p = store.get(id.get());
        return p.isPresent() && p.get().state == State.PENDING && p.get().playerId.equals(player.getUniqueId());
    }

    private static boolean isBundle(ItemStack item) {
        return item != null && item.getType().name().endsWith("BUNDLE");
    }
}
