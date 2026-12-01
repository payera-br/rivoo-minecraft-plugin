package dev.rivoo.minecraft.bukkit;

import dev.rivoo.minecraft.core.Money;
import dev.rivoo.minecraft.core.catalog.Catalog;
import dev.rivoo.minecraft.core.catalog.Product;
import dev.rivoo.minecraft.core.connect.EngineHolder;
import dev.rivoo.minecraft.core.delivery.BuyResult;
import dev.rivoo.minecraft.core.delivery.DeliveryEngine;
import dev.rivoo.minecraft.core.purchase.Purchase;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/** /comprar, igual ao do Paper. */
final class BuyCommand implements TabExecutor {
    static final String NOT_CONFIGURED = "A loja deste servidor ainda não foi configurada.";
    static final String GIFT = "presentear";
    static final String GIFT_USAGE = "/comprar presentear <nick> [pacote]";
    private static final Pattern NICK = Pattern.compile("^[A-Za-z0-9_.]{1,16}$");

    private final EngineHolder holder;
    private final Catalog catalog;
    private final LegacyView view;
    private final ShopMenu menu;

    BuyCommand(EngineHolder holder, Catalog catalog, LegacyView view, ShopMenu menu) {
        this.holder = holder;
        this.catalog = catalog;
        this.view = view;
        this.menu = menu;
    }

    private void showProducts(Player player) {
        if (!menu.open(player, catalog, null)) view.listProducts(player, catalog);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Somente jogadores.");
            return true;
        }
        Player player = (Player) sender;
        DeliveryEngine engine = holder.engine().orElse(null);
        if (engine == null) {
            player.sendMessage(NOT_CONFIGURED);
            return true;
        }
        String giftTo = null;
        String sku;
        if (args.length >= 1 && GIFT.equalsIgnoreCase(args[0])) {
            if (args.length < 2 || args.length > 3) {
                player.sendMessage(ChatColor.YELLOW + "Use " + GIFT_USAGE);
                return true;
            }
            giftTo = args[1];
            if (!NICK.matcher(giftTo).matches()) {
                player.sendMessage(ChatColor.RED + "Nick inválido.");
                return true;
            }
            if (giftTo.equalsIgnoreCase(player.getName())) {
                player.sendMessage(ChatColor.RED + "Você não pode presentear a si mesmo.");
                return true;
            }
            if (args.length == 2) {
                if (!menu.open(player, catalog, giftTo)) player.sendMessage(ChatColor.YELLOW + "Nenhum pacote pode ser presenteado agora.");
                return true;
            }
            sku = args[2];
        } else if (args.length == 1) {
            sku = args[0];
        } else {
            showProducts(player);
            return true;
        }
        Optional<Product> found = catalog.find(sku);
        if (!found.isPresent()) {
            showProducts(player);
            return true;
        }
        UUID id = player.getUniqueId();
        Product product = found.get();
        boolean hasOpenPix = false;
        for (Purchase p : engine.snapshot().pending()) {
            if (p.playerId.equals(id) && p.expiresAt.isAfter(Instant.now())) hasOpenPix = true;
        }
        if (!hasOpenPix) player.sendMessage(ChatColor.GRAY + "Gerando Pix de " + Money.format(product.price()) + "...");
        final String to = giftTo;
        engine.buy(id, player.getName(), sku, giftTo).thenAccept(result -> {
            Player online = Bukkit.getPlayer(id);
            if (online == null) return;
            if (to != null && (result instanceof BuyResult.Created || result instanceof BuyResult.Free || result instanceof BuyResult.PayOnSite)) {
                online.sendMessage(ChatColor.LIGHT_PURPLE + "Presente para " + to + ": " + product.name());
            }
            if (result instanceof BuyResult.Created) {
                BuyResult.Created c = (BuyResult.Created) result;
                view.created(online, c.purchase(), c.product(), c.superseded());
            } else if (result instanceof BuyResult.AlreadyPending) {
                BuyResult.AlreadyPending a = (BuyResult.AlreadyPending) result;
                view.reshown(online, a.purchase(), a.product());
            } else if (result instanceof BuyResult.Free) {
                view.free(online, ((BuyResult.Free) result).product());
            } else if (result instanceof BuyResult.PayOnSite) {
                BuyResult.PayOnSite s = (BuyResult.PayOnSite) result;
                view.payOnSite(online, s.product(), s.checkoutUrl());
            } else if (result instanceof BuyResult.UnknownProduct) {
                showProducts(online);
            } else if (result instanceof BuyResult.Failed) {
                online.sendMessage(ChatColor.RED + ((BuyResult.Failed) result).message());
            }
        });
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            List<String> options = new ArrayList<>(catalog.skus());
            options.add(GIFT);
            for (String o : options) if (o.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(o);
            return out;
        }
        if (GIFT.equalsIgnoreCase(args[0]) && args.length == 2) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                String n = p.getName();
                if (!n.equals(sender.getName()) && n.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(n);
            }
            return out;
        }
        if (GIFT.equalsIgnoreCase(args[0]) && args.length == 3) {
            for (Product p : catalog.all()) if (p.giftable()) out.add(p.sku());
            return out;
        }
        return Collections.emptyList();
    }
}
