package dev.rivoo.minecraft.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.ConsoleCommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import dev.rivoo.minecraft.core.api.OnlinePlayer;
import dev.rivoo.minecraft.core.platform.CommandRunner;
import dev.rivoo.minecraft.core.platform.Players;
import dev.rivoo.minecraft.core.proxy.ProxyHost;
import dev.rivoo.minecraft.core.proxy.ProxyRivoo;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/** O plugin no Velocity: entrega no console do proxy (ex.: LuckPerms da rede) e Pix por chat. */
// Descrito em velocity-plugin.json (módulo dist), com a versão do build.
public final class RivooVelocity implements ProxyHost {
    private final ProxyServer server;
    private final org.slf4j.Logger slf4j;
    private final Path dataDir;
    private final Logger log;
    private ProxyRivoo rivoo;

    @Inject
    public RivooVelocity(ProxyServer server, org.slf4j.Logger logger, @DataDirectory Path dataDir) {
        this.server = server;
        this.slf4j = logger;
        this.dataDir = dataDir;
        this.log = julFor(logger);
    }

    @Subscribe
    public void onInit(ProxyInitializeEvent event) {
        rivoo = new ProxyRivoo(this);
        rivoo.enable();
        server.getCommandManager().register(server.getCommandManager().metaBuilder("comprar").plugin(this).build(), new Buy());
        server.getCommandManager().register(server.getCommandManager().metaBuilder("rivoo").plugin(this).build(), new Admin());
    }

    @Subscribe
    public void onShutdown(ProxyShutdownEvent event) {
        if (rivoo != null) rivoo.disable();
    }

    @Subscribe
    public void onJoin(PostLoginEvent event) {
        if (rivoo != null) rivoo.playerJoined(event.getPlayer().getUniqueId(), event.getPlayer().getUsername());
    }

    private final class Buy implements SimpleCommand {
        @Override
        public void execute(Invocation inv) {
            if (!(inv.source() instanceof Player)) {
                inv.source().sendMessage(Component.text("Somente jogadores."));
                return;
            }
            Player p = (Player) inv.source();
            rivoo.buy(p.getUniqueId(), p.getUsername(), inv.arguments());
        }

        @Override
        public List<String> suggest(Invocation inv) {
            return rivoo.complete(inv.arguments());
        }
    }

    private final class Admin implements SimpleCommand {
        @Override
        public void execute(Invocation inv) {
            CommandSource src = inv.source();
            rivoo.admin(src instanceof ConsoleCommandSource, inv.arguments(), line -> src.sendMessage(Component.text(line)));
        }

        @Override
        public boolean hasPermission(Invocation inv) {
            return inv.source().hasPermission("rivoo.admin");
        }
    }

    // ---- ProxyHost ----

    @Override
    public Path dataFolder() {
        return dataDir;
    }

    @Override
    public Logger log() {
        return log;
    }

    @Override
    public String platform() {
        return "velocity";
    }

    @Override
    public String proxyVersion() {
        return server.getVersion().getName() + " " + server.getVersion().getVersion();
    }

    @Override
    public String pluginVersion() {
        return server.getPluginManager().fromInstance(this)
                .flatMap(c -> c.getDescription().getVersion()).orElse("dev");
    }

    @Override
    public Players players() {
        return new Players() {
            @Override
            public boolean isOnline(UUID player) {
                return server.getPlayer(player).isPresent();
            }

            @Override
            public Optional<String> name(UUID player) {
                return server.getPlayer(player).map(Player::getUsername);
            }

            @Override
            public Optional<UUID> onlineByName(String name) {
                return server.getPlayer(name).map(Player::getUniqueId);
            }

            /** O proxy não vê inventário: espaço nunca segura a entrega aqui. */
            @Override
            public int freeSlots(UUID player) {
                return 36;
            }

            @Override
            public List<OnlinePlayer> online() {
                List<OnlinePlayer> all = new ArrayList<>();
                for (Player p : server.getAllPlayers()) all.add(new OnlinePlayer(p.getUniqueId(), p.getUsername(), 36));
                return all;
            }

            @Override
            public void message(UUID player, String text) {
                RivooVelocity.this.message(player, text);
            }
        };
    }

    @Override
    public CommandRunner commands() {
        return command -> {
            CapturingSource source = new CapturingSource(server.getConsoleCommandSource());
            boolean found;
            try {
                found = server.getCommandManager().executeAsync(source, command).get(30, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Exception e) {
                return CommandRunner.Outcome.failed(e.getClass().getSimpleName() + ": " + e.getMessage(), null);
            }
            if (!found) return CommandRunner.Outcome.failed("O proxy não reconheceu o comando: " + command, null);
            CompletableFuture<CommandRunner.Outcome> late = source.replies.settled().thenApply(dev.rivoo.minecraft.core.proxy.ProxyReplies::read);
            return CommandRunner.Outcome.later(dev.rivoo.minecraft.core.proxy.ProxyReplies.read(source.replies.now()), late);
        };
    }

    @Override
    public void message(UUID player, String text) {
        server.getPlayer(player).ifPresent(p -> p.sendMessage(LegacyComponentSerializer.legacySection().deserialize(text)));
    }

    @Override
    public void actions(UUID player, String prefix, Action... actions) {
        Optional<Player> p = server.getPlayer(player);
        if (!p.isPresent()) return;
        Component line = LegacyComponentSerializer.legacySection().deserialize(prefix);
        for (Action a : actions) {
            ClickEvent click = a.kind == Action.Kind.COPY ? ClickEvent.copyToClipboard(a.value)
                    : a.kind == Action.Kind.URL ? ClickEvent.openUrl(a.value) : ClickEvent.runCommand(a.value);
            line = line.append(Component.text(a.label, a.kind == Action.Kind.URL ? NamedTextColor.YELLOW : NamedTextColor.GREEN, TextDecoration.BOLD)
                    .clickEvent(click).hoverEvent(HoverEvent.showText(Component.text(a.hover)))).append(Component.text(" "));
        }
        p.get().sendMessage(line);
    }

    @Override
    public void broadcastAdmins(String text) {
        for (Player p : server.getAllPlayers()) if (p.hasPermission("rivoo.admin")) p.sendMessage(Component.text(text));
    }

    /** java.util.logging do core escrevendo no logger do Velocity. */
    private static Logger julFor(org.slf4j.Logger slf4j) {
        Logger jul = Logger.getLogger("dev.rivoo.minecraft.velocity");
        jul.setUseParentHandlers(false);
        jul.setLevel(Level.INFO);
        jul.addHandler(new Handler() {
            @Override
            public void publish(LogRecord r) {
                String msg = r.getMessage();
                if (r.getLevel().intValue() >= Level.SEVERE.intValue()) slf4j.error(msg);
                else if (r.getLevel().intValue() >= Level.WARNING.intValue()) slf4j.warn(msg);
                else if (r.getLevel().intValue() >= Level.INFO.intValue()) slf4j.info(msg);
                else slf4j.debug(msg);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return jul;
    }
}
