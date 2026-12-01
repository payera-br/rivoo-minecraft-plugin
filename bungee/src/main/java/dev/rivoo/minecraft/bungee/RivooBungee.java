package dev.rivoo.minecraft.bungee;

import dev.rivoo.minecraft.core.api.OnlinePlayer;
import dev.rivoo.minecraft.core.platform.CommandRunner;
import dev.rivoo.minecraft.core.platform.Players;
import dev.rivoo.minecraft.core.proxy.ProxyHost;
import dev.rivoo.minecraft.core.proxy.ProxyReplies;
import dev.rivoo.minecraft.core.proxy.ProxyRivoo;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.event.PostLoginEvent;
import net.md_5.bungee.api.plugin.Command;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.api.plugin.TabExecutor;
import net.md_5.bungee.event.EventHandler;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

/** O plugin no BungeeCord (e forks): entrega no console do proxy (ex.: LuckPerms da rede) e Pix por chat. */
public final class RivooBungee extends Plugin implements ProxyHost, Listener {
    private ProxyRivoo rivoo;

    @Override
    public void onEnable() {
        rivoo = new ProxyRivoo(this);
        rivoo.enable();
        getProxy().getPluginManager().registerCommand(this, new Buy());
        getProxy().getPluginManager().registerCommand(this, new Admin());
        getProxy().getPluginManager().registerListener(this, this);
    }

    @Override
    public void onDisable() {
        if (rivoo != null) rivoo.disable();
    }

    @EventHandler
    public void onJoin(PostLoginEvent event) {
        if (rivoo != null) rivoo.playerJoined(event.getPlayer().getUniqueId(), event.getPlayer().getName());
    }

    private final class Buy extends Command implements TabExecutor {
        Buy() {
            super("comprar");
        }

        @Override
        public void execute(CommandSender sender, String[] args) {
            if (!(sender instanceof ProxiedPlayer)) {
                sender.sendMessage(new TextComponent("Somente jogadores."));
                return;
            }
            ProxiedPlayer p = (ProxiedPlayer) sender;
            rivoo.buy(p.getUniqueId(), p.getName(), args);
        }

        @Override
        public Iterable<String> onTabComplete(CommandSender sender, String[] args) {
            return rivoo.complete(args);
        }
    }

    private final class Admin extends Command {
        Admin() {
            super("rivoo", "rivoo.admin");
        }

        @Override
        public void execute(final CommandSender sender, String[] args) {
            rivoo.admin(!(sender instanceof ProxiedPlayer), args, line -> sender.sendMessage(new TextComponent(line)));
        }
    }

    // ---- ProxyHost ----

    @Override
    public Path dataFolder() {
        return getDataFolder().toPath();
    }

    @Override
    public Logger log() {
        return getLogger();
    }

    @Override
    public String platform() {
        return "bungeecord";
    }

    @Override
    public String proxyVersion() {
        return getProxy().getName() + " " + getProxy().getVersion();
    }

    @Override
    public String pluginVersion() {
        return getDescription().getVersion();
    }

    @Override
    public Players players() {
        return new Players() {
            @Override
            public boolean isOnline(UUID player) {
                return getProxy().getPlayer(player) != null;
            }

            @Override
            public Optional<String> name(UUID player) {
                ProxiedPlayer p = getProxy().getPlayer(player);
                return p == null ? Optional.<String>empty() : Optional.of(p.getName());
            }

            @Override
            public Optional<UUID> onlineByName(String name) {
                ProxiedPlayer p = getProxy().getPlayer(name);
                return p == null ? Optional.<UUID>empty() : Optional.of(p.getUniqueId());
            }

            /** O proxy não vê inventário: espaço nunca segura a entrega aqui. */
            @Override
            public int freeSlots(UUID player) {
                return 36;
            }

            @Override
            public List<OnlinePlayer> online() {
                List<OnlinePlayer> all = new ArrayList<>();
                for (ProxiedPlayer p : getProxy().getPlayers()) all.add(new OnlinePlayer(p.getUniqueId(), p.getName(), 36));
                return all;
            }

            @Override
            public void message(UUID player, String text) {
                RivooBungee.this.message(player, text);
            }
        };
    }

    @Override
    public CommandRunner commands() {
        return command -> {
            CapturingSender sender = new CapturingSender(getProxy().getConsole());
            boolean found = getProxy().getPluginManager().dispatchCommand(sender, command);
            if (!found) return CommandRunner.Outcome.failed("O proxy não reconheceu o comando: " + command, null);
            CompletableFuture<CommandRunner.Outcome> late = sender.replies.settled().thenApply(ProxyReplies::read);
            return CommandRunner.Outcome.later(ProxyReplies.read(sender.replies.now()), late);
        };
    }

    @Override
    public void message(UUID player, String text) {
        ProxiedPlayer p = getProxy().getPlayer(player);
        if (p != null) p.sendMessage(TextComponent.fromLegacyText(text));
    }

    @Override
    public void actions(UUID player, String prefix, Action... actions) {
        ProxiedPlayer p = getProxy().getPlayer(player);
        if (p == null) return;
        List<BaseComponent> parts = new ArrayList<>(Arrays.asList(TextComponent.fromLegacyText(prefix)));
        for (Action a : actions) {
            ClickEvent.Action kind = a.kind == Action.Kind.URL ? ClickEvent.Action.OPEN_URL
                    : a.kind == Action.Kind.RUN ? ClickEvent.Action.RUN_COMMAND : copy();
            if (kind == null) continue; // cliente sem "copiar": o checkout continua
            TextComponent c = new TextComponent(a.label);
            c.setColor(a.kind == Action.Kind.URL ? ChatColor.YELLOW : ChatColor.GREEN);
            c.setBold(true);
            c.setClickEvent(new ClickEvent(kind, a.value));
            c.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder(a.hover).create()));
            parts.add(c);
            parts.add(new TextComponent(" "));
        }
        p.sendMessage(parts.toArray(new BaseComponent[0]));
    }

    private static ClickEvent.Action copy() {
        try {
            return ClickEvent.Action.valueOf("COPY_TO_CLIPBOARD");
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    public void broadcastAdmins(String text) {
        for (ProxiedPlayer p : getProxy().getPlayers()) if (p.hasPermission("rivoo.admin")) p.sendMessage(new TextComponent(text));
    }
}
