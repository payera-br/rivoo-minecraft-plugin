package dev.rivoo.minecraft.paper;

import dev.rivoo.minecraft.core.api.RivooApi;
import dev.rivoo.minecraft.core.api.RivooClient;
import dev.rivoo.minecraft.core.catalog.Catalog;
import dev.rivoo.minecraft.core.connect.BootCheck;
import dev.rivoo.minecraft.core.connect.EngineHolder;
import dev.rivoo.minecraft.core.connect.KeyFile;
import dev.rivoo.minecraft.core.connect.PairingFlow;
import dev.rivoo.minecraft.core.connect.SecretConnector;
import dev.rivoo.minecraft.core.delivery.DeliveryConfig;
import dev.rivoo.minecraft.core.delivery.AckStore;
import dev.rivoo.minecraft.core.delivery.DeliveryEngine;
import dev.rivoo.minecraft.core.purchase.PurchaseStore;
import dev.rivoo.minecraft.core.purchase.State;
import dev.rivoo.minecraft.paper.commands.AdminCommand;
import dev.rivoo.minecraft.paper.commands.BuyCommand;
import dev.rivoo.minecraft.paper.hud.PaperPurchaseView;
import dev.rivoo.minecraft.paper.menu.ShopMenu;
import dev.rivoo.minecraft.paper.hud.PixHud;
import dev.rivoo.minecraft.paper.listener.PairingHint;
import dev.rivoo.minecraft.paper.listener.PlayerListener;
import dev.rivoo.minecraft.core.catalog.Product;
import dev.rivoo.minecraft.paper.map.MapGuard;
import dev.rivoo.minecraft.paper.map.QrMaps;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Monta as peças. Nenhuma regra de negócio aqui: o fluxo de dinheiro está no core. */
public final class PaperRivoo implements dev.rivoo.minecraft.core.platform.PluginImpl {
    private final JavaPlugin plugin;

    public PaperRivoo(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public static final String NOT_CONNECTED =
            "Loja não conectada. Veja o código de pareamento no console (rivoo connect gera outro) ou rode: rivoo secret <chave>";

    private final EngineHolder holder = new EngineHolder();
    private PairingFlow pairing;
    /** Resposta dos comandos de plugin no console; null sem log4j-core. */
    private ConsoleCapture console;

    @Override
    public void enable() {
        plugin.saveDefaultConfig();
        console = ConsoleCapture.install();
        if (console == null) plugin.getLogger().warning("Sem leitura da resposta dos comandos de plugin (servidor sem log4j-core): um erro deles não vira falha de entrega.");

        KeyFile keyFile = new KeyFile(plugin.getDataFolder().toPath().resolve("server.key"));
        Optional<String> serverKey;
        try {
            serverKey = keyFile.read();
        } catch (java.io.IOException e) {
            plugin.getLogger().severe("Falha lendo plugins/Rivoo/server.key: " + e.getMessage());
            serverKey = Optional.empty();
        }
        if (serverKey.isPresent() && !serverKey.get().startsWith(RivooClient.KEY_PREFIX)) {
            // Chave cpk_ das versões 0.x: a Rivoo não a aceita mais. Pareamento novo; o arquivo é sobrescrito.
            plugin.getLogger().warning("server.key é da versão antiga do plugin (antes da 1.0.0) e não vale na Rivoo atual."
                    + " Pareie de novo com o código abaixo.");
            serverKey = Optional.empty();
        }
        if (!plugin.getConfig().getString("rivoo.api-key", "").isBlank()) {
            plugin.getLogger().warning("rivoo.api-key no config.yml não é mais usada (chave de empresa). Pareie o servidor pelo código.");
        }

        PurchaseStore store = new PurchaseStore(plugin.getDataFolder().toPath().resolve("purchases.json"), plugin.getLogger(),
                Clock.systemUTC());
        try {
            store.load();
        } catch (IllegalStateException e) {
            plugin.getLogger().severe(e.getMessage() + " Plugin desativado.");
            plugin.getServer().getPluginManager().disablePlugin(plugin);
            return;
        }
        Catalog catalog = new Catalog(List.of());
        PixHud hud = new PixHud(plugin);
        QrMaps maps = new QrMaps(new NamespacedKey(plugin, "charge-id"), store,
                p -> catalog.find(p.sku).map(Product::name).orElse(p.sku));
        PaperPurchaseView view = new PaperPurchaseView(plugin, plugin.getServer(), hud, maps, store);

        String version = plugin.getPluginMeta().getVersion();
        PairingFlow.ServerFacts facts = new PairingFlow.ServerFacts(version, Bukkit.getMinecraftVersion(),
                PlainTextComponentSerializer.plainText().serialize(plugin.getServer().motd()), plugin.getServer().getPort());
        SecretConnector connector = new SecretConnector(this::clientFor, keyFile,
                (api, info) -> PaperScheduler.global(plugin, () -> {
                    if (pairing != null) pairing.stop();
                    BootCheck.warnIfOutdated(info, version, plugin.getLogger());
                    holder.swap(engineFor(api, facts, store, catalog, view), info);
                }));
        pairing = new PairingFlow(new RivooClient(apiUrl(), null, version), connector, facts,
                Clock.systemUTC(), plugin.getLogger(), this::announce, PairingFlow::randomSecret);
        Bukkit.getAsyncScheduler().runAtFixedRate(plugin, t -> pairing.tick(), 1, 1, java.util.concurrent.TimeUnit.SECONDS);

        ShopMenu menu = new ShopMenu();
        plugin.getServer().getPluginManager().registerEvents(menu, plugin);
        BuyCommand buy = new BuyCommand(plugin, holder, catalog, view, menu);
        Objects.requireNonNull(plugin.getCommand("comprar")).setExecutor(buy);
        Objects.requireNonNull(plugin.getCommand("comprar")).setTabCompleter(buy);
        AdminCommand admin = new AdminCommand(holder, store, connector, pairing,
                task -> PaperScheduler.async(plugin, task), plugin.getLogger());
        Objects.requireNonNull(plugin.getCommand("rivoo")).setExecutor(admin);
        Objects.requireNonNull(plugin.getCommand("rivoo")).setTabCompleter(admin);
        MapGuard guard = new MapGuard(maps, store);
        plugin.getServer().getPluginManager().registerEvents(new PlayerListener(plugin, holder, store, maps, hud, view, guard), plugin);
        PaperScheduler.globalTimer(plugin, view::tickSecond, 20L);

        plugin.getServer().getPluginManager().registerEvents(maps, plugin);
        plugin.getServer().getPluginManager().registerEvents(guard, plugin);
        plugin.getServer().getPluginManager().registerEvents(new PairingHint(plugin, pairing), plugin);
        PaperScheduler.globalTimer(plugin, () -> Bukkit.getOnlinePlayers().forEach(p -> PaperScheduler.onEntity(plugin, p, 0L, () -> guard.sweep(p))), 600L);
        maps.restoreAll();

        if (serverKey.isPresent()) {
            RivooApi api = clientFor(serverKey.get());
            DeliveryEngine boot = engineFor(api, facts, store, catalog, view);
            holder.swap(boot, null);
            // Só informativo: o motor já roda. Revogada → o aviso de chave revogada, uma vez.
            PaperScheduler.async(plugin, () -> BootCheck.run(api, boot, holder, plugin.getLogger(),
                    task -> PaperScheduler.global(plugin, task), version));
        } else {
            pairing.start();
        }
        plugin.getLogger().info("Rivoo ativo. Pix abertos: " + store.inState(State.PENDING).size());
    }

    private String apiUrl() {
        return plugin.getConfig().getString("rivoo.api-url", "https://api.rivoo.gg");
    }

    private RivooApi clientFor(String key) {
        return new RivooClient(apiUrl(), key, plugin.getPluginMeta().getVersion());
    }

    /** Console + ops online: quem vê o console também sabe para qual loja o servidor foi. */
    private void announce(String message) {
        plugin.getLogger().info(message);
        PaperScheduler.global(plugin, () -> Bukkit.getOnlinePlayers().stream()
                .filter(Player::isOp).forEach(p -> p.sendMessage(message)));
    }

    private DeliveryEngine engineFor(RivooApi api, PairingFlow.ServerFacts facts, PurchaseStore store, Catalog catalog,
                                     PaperPurchaseView view) {
        // Mesmos campos que o pareamento manda: o painel mostra os dados do servidor.
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("gameVersion", facts.mcVersion());
        details.put("motd", RivooClient.cleanMotd(facts.motd()));
        if (facts.port() > 0) details.put("port", facts.port());
        DeliveryConfig config = PaperConfig.delivery(plugin.getConfig(), facts.pluginVersion(), details);
        DeliveryEngine engine = new DeliveryEngine(api, store, catalog, new PaperScheduler(plugin),
                new PaperPlayers(plugin.getServer()), new PaperCommands(plugin.getServer(), console), view,
                config, new AckStore(plugin.getDataFolder().toPath().resolve("acks.json"), plugin.getLogger()), plugin.getLogger(),
                Clock.systemUTC());
        // Chave revogada (no polling ou na checagem de subida): o pareamento recomeça sozinho.
        engine.onRevoked(pairing::startIfIdle);
        return engine;
    }

    @Override
    public void disable() {
        if (pairing != null) pairing.stop();
        holder.stop();
        if (console != null) console.uninstall();
        console = null;
    }
}
