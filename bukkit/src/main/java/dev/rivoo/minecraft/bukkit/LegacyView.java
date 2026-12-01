package dev.rivoo.minecraft.bukkit;

import dev.rivoo.minecraft.core.Money;
import dev.rivoo.minecraft.core.catalog.Catalog;
import dev.rivoo.minecraft.core.catalog.Product;
import dev.rivoo.minecraft.core.platform.PurchaseView;
import dev.rivoo.minecraft.core.purchase.Purchase;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.ChatColor;
import org.bukkit.Server;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.logging.Level;

/**
 * Tudo que o jogador vê de uma compra em servidores sem o Paper novo: mapa com o QR, título, som e
 * links clicáveis no chat (quando o servidor tem a API de chat do Spigot). Thread do jogo.
 */
final class LegacyView implements PurchaseView {
    /** Copiar para a área de transferência existe a partir do 1.15. */
    private static final ClickEvent.Action COPY = copyAction();

    private final Server server;
    private final QrMaps maps;

    LegacyView(Server server, QrMaps maps) {
        this.server = server;
        this.maps = maps;
    }

    void created(Player player, Purchase p, Product product, List<Purchase> superseded) {
        for (Purchase old : superseded) maps.removeFrom(player, old.chargeId);
        giveMap(player, p, product);
        sendPaymentInfo(player, p);
        Compat.title(player, ChatColor.GREEN + "" + ChatColor.BOLD + "Pergaminho de Pix", ChatColor.YELLOW + "Escaneie o QR no mapa");
        sound(player, "UI_CARTOGRAPHY_TABLE_TAKE_RESULT", "ITEM_BOOK_PAGE_TURN", "ORB_PICKUP");
    }

    void reshown(Player player, Purchase p, Product product) {
        player.sendMessage(ChatColor.YELLOW + "Você já tem um Pix aguardando pagamento:");
        maps.removeFrom(player, p.chargeId);
        giveMap(player, p, product);
        sendPaymentInfo(player, p);
    }

    void free(Player player, Product product) {
        player.sendMessage(ChatColor.GREEN + "Pedido confirmado! Entregando " + product.name() + ".");
    }

    @Override
    public void paid(Purchase p, Product product) {
        Player player = server.getPlayer(p.playerId);
        if (player == null) return;
        maps.removeFrom(player, p.chargeId);
        player.sendMessage(ChatColor.GREEN + "Pagamento confirmado! Entregando " + product.name() + ".");
        Compat.title(player, ChatColor.GREEN + "" + ChatColor.BOLD + "Pagamento confirmado!", ChatColor.WHITE + product.name() + " entregue");
        sound(player, "UI_TOAST_CHALLENGE_COMPLETE", "ENTITY_PLAYER_LEVELUP", "LEVEL_UP");
    }

    @Override
    public void expired(Purchase p, boolean replacedByNewer) {
        Player player = server.getPlayer(p.playerId);
        if (player == null) return;
        maps.removeFrom(player, p.chargeId);
        if (replacedByNewer) return;
        Compat.title(player, ChatColor.RED + "" + ChatColor.BOLD + "Pix expirado", ChatColor.GRAY + "Use /comprar " + p.sku + " para gerar outro");
        player.sendMessage(ChatColor.RED + "Seu Pix expirou. Use /comprar " + p.sku + " para gerar outro.");
        sound(player, "ENTITY_VILLAGER_NO", "VILLAGER_NO");
    }

    @Override
    public void paidWhileOffline(Purchase p) {
        // nada na tela: o mapa some na varredura do próximo login
    }

    void payOnSite(Player player, Product product, String url) {
        TextComponent pay = link("[Pagar no site]", ChatColor.YELLOW, new ClickEvent(ClickEvent.Action.OPEN_URL, url), url);
        if (!send(player, new TextComponent(ChatColor.AQUA + product.name() + " - " + Money.format(product.price()) + ". "), pay)) {
            player.sendMessage(ChatColor.AQUA + product.name() + " - " + Money.format(product.price()) + ". Pague em: " + url);
        }
        player.sendMessage(ChatColor.GRAY + "Esta loja não está recebendo Pix no jogo agora. Pague pelo link; "
                + "o item chega aqui assim que o pagamento for confirmado.");
    }

    void listProducts(Player player, Catalog catalog) {
        if (catalog.all().isEmpty()) {
            player.sendMessage(ChatColor.GRAY + "Nenhum produto à venda ainda.");
            return;
        }
        player.sendMessage(ChatColor.GOLD + "Produtos disponíveis:");
        for (Product product : catalog.all()) {
            String line = ChatColor.WHITE + " " + product.name() + " - " + Money.format(product.price()) + " ";
            TextComponent buy = link("[/comprar " + product.sku() + "]", ChatColor.GREEN,
                    new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/comprar " + product.sku()), "Comprar");
            if (!send(player, new TextComponent(line), buy)) player.sendMessage(line + ChatColor.GREEN + "/comprar " + product.sku());
        }
    }

    void giveMap(Player player, Purchase p, Product product) {
        try {
            ItemStack map = maps.itemFor(player, p, product.name());
            ItemStack current = Compat.inHand(player);
            Compat.setInHand(player, map);
            if (!Compat.isAir(current)) {
                for (ItemStack left : player.getInventory().addItem(current).values()) {
                    player.getWorld().dropItem(player.getLocation(), left);
                }
            }
        } catch (Exception e) {
            server.getLogger().log(Level.WARNING, "Falha ao gerar mapa QR: " + e.getMessage());
        }
    }

    private void sendPaymentInfo(Player player, Purchase p) {
        long minutes = Math.max(0, Duration.between(Instant.now(), p.expiresAt).toMinutes());
        String head = ChatColor.AQUA + "Pix de " + Money.format(p.amount) + " - expira em " + minutes + " min. ";
        TextComponent open = link("[Abrir checkout]", ChatColor.YELLOW, new ClickEvent(ClickEvent.Action.OPEN_URL, p.url), p.url);
        boolean sent = COPY == null
                ? send(player, new TextComponent(head), open)
                : send(player, new TextComponent(head),
                        link("[Copiar Pix]", ChatColor.GREEN, new ClickEvent(COPY, p.brCode), "Copia o código Pix copia e cola"),
                        new TextComponent(" "), open);
        if (!sent) player.sendMessage(head + ChatColor.YELLOW + p.url);
        player.sendMessage(ChatColor.GRAY + "Segure o mapa para ver o QR Code.");
    }

    private static TextComponent link(String text, ChatColor color, ClickEvent click, String hover) {
        TextComponent c = new TextComponent(text);
        c.setColor(net.md_5.bungee.api.ChatColor.valueOf(color.name()));
        c.setBold(true);
        c.setClickEvent(click);
        c.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder(hover).create()));
        return c;
    }

    /** Mensagem com partes clicáveis; false quando o servidor não tem a API de chat do Spigot. */
    private static boolean send(Player player, BaseComponent... parts) {
        try {
            player.spigot().sendMessage(parts);
            return true;
        } catch (LinkageError | RuntimeException e) {
            return false;
        }
    }

    private static ClickEvent.Action copyAction() {
        try {
            return ClickEvent.Action.valueOf("COPY_TO_CLIPBOARD");
        } catch (IllegalArgumentException | LinkageError e) {
            return null;
        }
    }

    /** O primeiro som que existe nesta versão (os nomes mudaram no 1.9 e no 1.13). */
    static void sound(Player player, String... names) {
        for (String name : names) {
            try {
                player.playSound(player.getLocation(), Sound.valueOf(name), 1f, 1f);
                return;
            } catch (IllegalArgumentException | LinkageError e) {
                // próximo nome
            } catch (RuntimeException e) {
                return;
            }
        }
    }
}
