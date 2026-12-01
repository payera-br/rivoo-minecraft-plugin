package dev.rivoo.minecraft.bukkit;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import dev.rivoo.minecraft.core.Money;
import dev.rivoo.minecraft.core.purchase.Purchase;
import dev.rivoo.minecraft.core.purchase.PurchaseStore;
import dev.rivoo.minecraft.core.purchase.State;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.MapInitializeEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * Mapa com o QR do Pix, do 1.8 ao mais novo. Um mapa por compra (id gravado na compra), redesenhado
 * após restart. O mapa é reconhecido pelo id (sem dados no item: o 1.8 não tem onde guardar).
 */
final class QrMaps implements Listener {
    private final PurchaseStore store;

    QrMaps(PurchaseStore store) {
        this.store = store;
    }

    ItemStack itemFor(Player player, Purchase p, String title) throws WriterException {
        MapView view = p.mapId == null ? null : Compat.getMap(p.mapId);
        if (view == null) {
            view = Bukkit.createMap(player.getWorld());
            store.setMapId(p, Compat.mapId(view));
        }
        install(view, p);
        ItemStack item = Compat.mapItem(view);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.AQUA + "Pergaminho de Pix");
        meta.setLore(Arrays.asList(ChatColor.GRAY + title + " · " + Money.format(p.amount),
                ChatColor.DARK_PURPLE + "" + ChatColor.ITALIC + "Escaneie com o app do banco"));
        item.setItemMeta(meta);
        return item;
    }

    /** Depois de um restart os renderers somem: reinstala nos mapas de Pix ainda aberto. */
    void restoreAll() {
        for (Purchase p : store.inState(State.PENDING)) {
            if (p.mapId == null) continue;
            MapView view = Compat.getMap(p.mapId);
            if (view != null) safeInstall(view, p);
        }
    }

    @EventHandler
    public void onMapInit(MapInitializeEvent event) {
        Optional<Purchase> p = store.byMapId(Compat.mapId(event.getMap()));
        if (p.isPresent()) safeInstall(event.getMap(), p.get());
    }

    private void safeInstall(MapView view, Purchase p) {
        try {
            install(view, p);
        } catch (WriterException | RuntimeException e) {
            Bukkit.getLogger().warning("[Rivoo] Falha ao redesenhar o mapa de " + p.chargeId + ": " + e.getMessage());
        }
    }

    private void install(MapView view, Purchase p) throws WriterException {
        BitMatrix matrix = null;
        if (p.brCode != null && !p.brCode.isEmpty()) {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.MARGIN, 0);
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.L);
            matrix = new QRCodeWriter().encode(p.brCode, BarcodeFormat.QR_CODE, 0, 0, hints);
        }
        for (MapRenderer r : view.getRenderers()) view.removeRenderer(r);
        String chargeId = p.chargeId;
        view.addRenderer(new QrRenderer(matrix, "PIX - " + Money.format(p.amount), p.playerId, () -> {
            Optional<Purchase> now = store.get(chargeId);
            return now.isPresent() && now.get().state == State.PENDING;
        }));
    }

    boolean isPixMap(ItemStack it) {
        return chargeIdOf(it).isPresent();
    }

    Optional<String> chargeIdOf(ItemStack it) {
        int id = Compat.mapIdOf(it);
        if (id < 0) return Optional.empty();
        Optional<Purchase> p = store.byMapId(id);
        return p.isPresent() ? Optional.of(p.get().chargeId) : Optional.<String>empty();
    }

    /** Remove do inventário (no 1.9+ o getContents inclui a mão secundária) e do cursor os mapas da cobrança. */
    void removeFrom(Player player, String chargeId) {
        ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            if (chargeId.equals(chargeIdOf(contents[i]).orElse(null))) player.getInventory().setItem(i, null);
        }
        if (chargeId.equals(chargeIdOf(player.getItemOnCursor()).orElse(null))) player.setItemOnCursor(null);
    }
}
