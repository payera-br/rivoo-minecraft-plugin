package dev.rivoo.minecraft.bukkit;

import dev.rivoo.minecraft.core.J8;
import dev.rivoo.minecraft.core.api.RivooApi;
import dev.rivoo.minecraft.core.api.RivooClient;
import dev.rivoo.minecraft.core.catalog.Catalog;
import dev.rivoo.minecraft.core.catalog.Product;
import dev.rivoo.minecraft.core.connect.BootCheck;
import dev.rivoo.minecraft.core.connect.EngineHolder;
import dev.rivoo.minecraft.core.connect.KeyFile;
import dev.rivoo.minecraft.core.connect.PairingFlow;
import dev.rivoo.minecraft.core.connect.SecretConnector;
import dev.rivoo.minecraft.core.delivery.AckStore;
import dev.rivoo.minecraft.core.delivery.DeliveryConfig;
import dev.rivoo.minecraft.core.delivery.DeliveryEngine;
import dev.rivoo.minecraft.core.platform.PluginImpl;
import dev.rivoo.minecraft.core.purchase.PurchaseStore;
import dev.rivoo.minecraft.core.purchase.State;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * O plugin em Spigot, Paper antigo e forks, do 1.8.8 ao mais novo, em Java 8 ou mais: o mesmo core
 * (fila, ack, Pix, pareamento) do Paper; a tela usa só o que cada versão tem.
 */
public final class LegacyRivoo implements PluginImpl {
    static final String NOT_CONNECTED =
            "Loja não conectada. Veja o código de pareamento no console (rivoo connect gera outro) ou rode: rivoo secret <chave>";

    private final JavaPlugin plugin;
    private final Logger log;
    private final EngineHolder holder = new EngineHolder();
    private PairingFlow pairing;
    private ConsoleCapture console;

    public LegacyRivoo(JavaPlugin plugin) {
        this.plugin = plugin;
        this.log = plugin.getLogger();
    }

    @Override
    public void enable() {
        plugin.saveDefaultConfig();
        console = ConsoleCapture.install();
        if (console == null) log.warning("Sem leitura da resposta dos comandos (servidor sem log4j-core): um erro deles não vira falha de entrega.");

        KeyFile keyFile = new KeyFile(plugin.getDataFolder().toPath().resolve("server.key"));
        Optional<String> serverKey;
        try {
            serverKey = keyFile.read();
        } catch (java.io.IOException e) {
            log.severe("Falha lendo plugins/Rivoo/server.key: " + e.getMessage());
            serverKey = Optional.empty();
        }
        if (serverKey.isPresent() && !serverKey.get().startsWith(RivooClient.KEY_PREFIX)) {
            log.warning("server.key é da versão antiga do plugin (antes da 1.0.0) e não vale na Rivoo atual. Pareie de novo com o código abaixo.");
            serverKey = Optional.empty();
        }

        final PurchaseStore store = new PurchaseStore(plugin.getDataFolder().toPath().resolve("purchases.json"), log, Clock.systemUTC());
        try {
            store.load();
        } catch (IllegalStateException e) {
            log.severe(e.getMessage() + " Plugin desativado.");
            Bukkit.getPluginManager().disablePlugin(plugin);
            return;
        }
        final Catalog catalog = new Catalog(J8.<Product>list());
        QrMaps maps = new QrMaps(store);
        final LegacyView view = new LegacyView(plugin.getServer(), maps);

        final String version = plugin.getDescription().getVersion();
        final PairingFlow.ServerFacts facts = new PairingFlow.ServerFacts(version, minecraftVersion(),
                plugin.getServer().getMotd(), plugin.getServer().getPort());
        final SecretConnector connector = new SecretConnector(this::clientFor, keyFile,
                (api, info) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (pairing != null) pairing.stop();
                    BootCheck.warnIfOutdated(info, version, log);
                    holder.swap(engineFor(api, facts, store, catalog, view), info);
                }));
        pairing = new PairingFlow(new RivooClient(apiUrl(), null, version), connector, facts,
                Clock.systemUTC(), log, this::announce, PairingFlow::randomSecret);
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, pairing::tick, 20L, 20L);

        ShopMenu menu = new ShopMenu();
        Bukkit.getPluginManager().registerEvents(menu, plugin);
        BuyCommand buy = new BuyCommand(holder, catalog, view, menu);
        command("comprar").setExecutor(buy);
        command("comprar").setTabCompleter(buy);
        AdminCommand admin = new AdminCommand(holder, store, connector, pairing,
                task -> Bukkit.getScheduler().runTaskAsynchronously(plugin, task), log);
        command("rivoo").setExecutor(admin);
        command("rivoo").setTabCompleter(admin);
        final MapGuard guard = new MapGuard(maps, store);
        Bukkit.getPluginManager().registerEvents(new PlayerListener(plugin, holder, store, maps, view, guard), plugin);
        Bukkit.getPluginManager().registerEvents(maps, plugin);
        Bukkit.getPluginManager().registerEvents(guard, plugin);
        Bukkit.getPluginManager().registerEvents(new PairingHint(plugin, pairing), plugin);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> guard.sweepOnline(plugin.getServer()), 600L, 600L);
        maps.restoreAll();

        if (serverKey.isPresent()) {
            final RivooApi api = clientFor(serverKey.get());
            final DeliveryEngine boot = engineFor(api, facts, store, catalog, view);
            holder.swap(boot, null);
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> BootCheck.run(api, boot, holder, log,
                    task -> Bukkit.getScheduler().runTask(plugin, task), version));
        } else {
            pairing.start();
        }
        log.info("Rivoo ativo (" + Platform.describe() + "). Pix abertos: " + store.inState(State.PENDING).size());
    }

    private PluginCommand command(String name) {
        PluginCommand c = plugin.getCommand(name);
        if (c == null) throw new IllegalStateException("comando /" + name + " ausente do plugin.yml");
        return c;
    }

    /** "1.8.8" de "git-Spigot-db6de12-18fbb24 (MC: 1.8.8)". */
    static String minecraftVersion() {
        String v = Bukkit.getVersion();
        int i = v.indexOf("(MC: ");
        if (i >= 0) {
            int end = v.indexOf(')', i);
            if (end > i) return v.substring(i + 5, end).trim();
        }
        String b = Bukkit.getBukkitVersion();
        int dash = b.indexOf('-');
        return dash > 0 ? b.substring(0, dash) : b;
    }

    private String apiUrl() {
        return plugin.getConfig().getString("rivoo.api-url", "https://api.rivoo.gg");
    }

    private RivooApi clientFor(String key) {
        return new RivooClient(apiUrl(), key, plugin.getDescription().getVersion());
    }

    private void announce(final String message) {
        log.info(message);
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) if (p.isOp()) p.sendMessage(message);
        });
    }

    private DeliveryEngine engineFor(RivooApi api, PairingFlow.ServerFacts facts, PurchaseStore store, Catalog catalog,
                                     LegacyView view) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("gameVersion", facts.mcVersion());
        details.put("motd", RivooClient.cleanMotd(facts.motd()));
        if (facts.port() > 0) details.put("port", facts.port());
        details.put("platform", Platform.name());
        DeliveryEngine engine = new DeliveryEngine(api, store, catalog, new BukkitScheduler(plugin),
                new BukkitPlayers(plugin.getServer()), new BukkitCommands(plugin.getServer(), console), view,
                delivery(plugin.getConfig(), facts.pluginVersion(), details),
                new AckStore(plugin.getDataFolder().toPath().resolve("acks.json"), log), log, Clock.systemUTC());
        engine.onRevoked(pairing::startIfIdle);
        return engine;
    }

    static DeliveryConfig delivery(FileConfiguration config, String agentVersion, Map<String, Object> details) {
        return new DeliveryConfig(
                Duration.ofSeconds(Math.max(1, config.getLong("delivery.interval-seconds", 2))),
                (int) Math.min(30, Math.max(0, config.getLong("delivery.wait-seconds", 5))),
                Duration.ofSeconds(Math.max(3, config.getLong("polling.interval-seconds", 3))),
                Duration.ofSeconds(60),
                agentVersion, details);
    }

    @Override
    public void disable() {
        if (pairing != null) pairing.stop();
        holder.stop();
        if (console != null) console.uninstall();
        console = null;
    }
}
