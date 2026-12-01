package dev.rivoo.minecraft.bukkit;

import dev.rivoo.minecraft.core.connect.PairingFlow;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

/** Servidor ainda sem loja: quem é OP vê o código de pareamento ao entrar, sem procurar no console. */
final class PairingHint implements Listener {
    private final Plugin plugin;
    private final PairingFlow pairing;

    PairingHint(Plugin plugin, PairingFlow pairing) {
        this.plugin = plugin;
        this.pairing = pairing;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        final Player player = event.getPlayer();
        if (!player.isOp()) return;
        Bukkit.getScheduler().runTaskLater(plugin, new Runnable() {
            @Override
            public void run() {
                if (!player.isOnline() || !player.isOp()) return;
                String hint = pairing.chatHint().orElse(null);
                if (hint != null) player.sendMessage(hint);
            }
        }, 40L);
    }
}
