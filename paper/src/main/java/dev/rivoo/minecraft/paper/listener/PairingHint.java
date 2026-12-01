package dev.rivoo.minecraft.paper.listener;

import dev.rivoo.minecraft.core.connect.PairingFlow;
import dev.rivoo.minecraft.paper.PaperScheduler;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;

/** Servidor ainda sem loja: quem é OP vê o código de pareamento ao entrar, sem procurar no console. */
public final class PairingHint implements Listener {
    private final Plugin plugin;
    private final PairingFlow pairing;

    public PairingHint(Plugin plugin, PairingFlow pairing) {
        this.plugin = plugin;
        this.pairing = pairing;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!player.isOp()) return;
        PaperScheduler.onEntity(plugin, player, 40L, () -> {
            if (player.isOnline() && player.isOp()) pairing.chatHint().ifPresent(player::sendMessage);
        });
    }
}
