package dev.rivoo.minecraft.core.proxy;

import dev.rivoo.minecraft.core.J8;
import dev.rivoo.minecraft.core.Money;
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
import dev.rivoo.minecraft.core.delivery.BuyResult;
import dev.rivoo.minecraft.core.delivery.DeliveryConfig;
import dev.rivoo.minecraft.core.delivery.DeliveryEngine;
import dev.rivoo.minecraft.core.delivery.Snapshot;
import dev.rivoo.minecraft.core.platform.PurchaseView;
import dev.rivoo.minecraft.core.purchase.Purchase;
import dev.rivoo.minecraft.core.purchase.PurchaseStore;
import dev.rivoo.minecraft.core.purchase.State;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * O plugin num proxy (Velocity, BungeeCord): o mesmo core do servidor (pareamento, fila, ack, Pix),
 * com o Pix por chat (sem mapa) e comandos rodando no console do proxy. Cada proxy só traduz
 * {@link ProxyHost}, /comprar e rivoo.
 */
public final class ProxyRivoo {
    public static final String NOT_CONNECTED =
            "Loja não conectada. Veja o código de pareamento no console (rivoo connect gera outro) ou rode: rivoo secret <chave>";
    static final String GIFT = "presentear";
    private static final Pattern NICK = Pattern.compile("^[A-Za-z0-9_.]{1,16}$");

    private final ProxyHost host;
    private final Logger log;
    private final EngineHolder holder = new EngineHolder();
    private final ExecutorScheduler scheduler = new ExecutorScheduler();
    private final Catalog catalog = new Catalog(J8.<Product>list());
    private PurchaseStore store;
    private PairingFlow pairing;
    private SecretConnector connector;
    private Properties config = new Properties();

    public ProxyRivoo(ProxyHost host) {
        this.host = host;
        this.log = host.log();
    }

    public void enable() {
        Path dir = host.dataFolder();
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            log.severe("Falha criando " + dir + ": " + e.getMessage());
        }
        config = loadConfig(dir.resolve("config.properties"));
        KeyFile keyFile = new KeyFile(dir.resolve("server.key"));
        Optional<String> key;
        try {
            key = keyFile.read();
        } catch (IOException e) {
            log.severe("Falha lendo server.key: " + e.getMessage());
            key = Optional.empty();
        }
        store = new PurchaseStore(dir.resolve("purchases.json"), log, Clock.systemUTC());
        try {
            store.load();
        } catch (IllegalStateException e) {
            log.severe(e.getMessage() + " Plugin desativado.");
            return;
        }
        final View view = new View();
        final PairingFlow.ServerFacts facts = new PairingFlow.ServerFacts(host.pluginVersion(), host.proxyVersion(), null, 0);
        connector = new SecretConnector(this::clientFor, keyFile, (api, info) -> scheduler.sync(() -> {
            if (pairing != null) pairing.stop();
            BootCheck.warnIfOutdated(info, host.pluginVersion(), log);
            holder.swap(engineFor(api, facts, view), info);
        }));
        pairing = new PairingFlow(new RivooClient(apiUrl(), null, host.pluginVersion()), connector, facts,
                Clock.systemUTC(), log, this::announce, PairingFlow::randomSecret);
        scheduler.repeatAsync(pairing::tick, Duration.ofSeconds(1));
        if (key.isPresent() && key.get().startsWith(RivooClient.KEY_PREFIX)) {
            final RivooApi api = clientFor(key.get());
            final DeliveryEngine boot = engineFor(api, facts, view);
            holder.swap(boot, null);
            scheduler.async(() -> BootCheck.run(api, boot, holder, log, scheduler::sync, host.pluginVersion()));
        } else {
            pairing.start();
        }
        log.info("Rivoo ativo (" + host.platform() + " " + host.proxyVersion() + "). Pix abertos: " + store.inState(State.PENDING).size());
    }

    public void disable() {
        if (pairing != null) pairing.stop();
        holder.stop();
        scheduler.shutdown();
    }

    /** Quando um jogador entra na rede: o que espera por ele sai na hora. */
    public void playerJoined(UUID player, String name) {
        Optional<DeliveryEngine> e = holder.engine();
        if (!e.isPresent()) return;
        scheduler.sync(() -> e.get().playerJoined());
        e.get().announcePending(player, name);
    }

    // ---- /comprar ----

    public void buy(UUID player, String name, String[] args) {
        Optional<DeliveryEngine> found = holder.engine();
        if (!found.isPresent()) {
            host.message(player, "§cA loja deste servidor ainda não foi configurada.");
            return;
        }
        DeliveryEngine engine = found.get();
        String giftTo = null;
        String sku;
        if (args.length >= 1 && GIFT.equalsIgnoreCase(args[0])) {
            if (args.length != 3) {
                host.message(player, "§eUse /comprar presentear <nick> <pacote>");
                return;
            }
            giftTo = args[1];
            if (!NICK.matcher(giftTo).matches() || giftTo.equalsIgnoreCase(name)) {
                host.message(player, "§cNick inválido.");
                return;
            }
            sku = args[2];
        } else if (args.length == 1) {
            sku = args[0];
        } else {
            listProducts(player);
            return;
        }
        Optional<Product> product = catalog.find(sku);
        if (!product.isPresent()) {
            listProducts(player);
            return;
        }
        host.message(player, "§7Gerando Pix de " + Money.format(product.get().price()) + "...");
        final String to = giftTo;
        final Product p = product.get();
        scheduler.sync(() -> engine.buy(player, name, sku, to).thenAccept(r -> answer(player, r, to, p)));
    }

    private void answer(UUID player, BuyResult result, String to, Product product) {
        if (to != null && (result instanceof BuyResult.Created || result instanceof BuyResult.Free || result instanceof BuyResult.PayOnSite)) {
            host.message(player, "§dPresente para " + to + ": " + product.name());
        }
        if (result instanceof BuyResult.Created) {
            pix(player, ((BuyResult.Created) result).purchase());
        } else if (result instanceof BuyResult.AlreadyPending) {
            host.message(player, "§eVocê já tem um Pix aguardando pagamento:");
            pix(player, ((BuyResult.AlreadyPending) result).purchase());
        } else if (result instanceof BuyResult.Free) {
            host.message(player, "§aPedido confirmado! Entregando " + product.name() + ".");
        } else if (result instanceof BuyResult.PayOnSite) {
            String url = ((BuyResult.PayOnSite) result).checkoutUrl();
            host.actions(player, "§b" + product.name() + " - " + Money.format(product.price()) + ". ",
                    new ProxyHost.Action("[Pagar no site]", ProxyHost.Action.Kind.URL, url, url));
        } else if (result instanceof BuyResult.UnknownProduct) {
            listProducts(player);
        } else if (result instanceof BuyResult.Failed) {
            host.message(player, "§c" + ((BuyResult.Failed) result).message());
        }
    }

    private void pix(UUID player, Purchase p) {
        long minutes = Math.max(0, Duration.between(Instant.now(), p.expiresAt).toMinutes());
        host.actions(player, "§bPix de " + Money.format(p.amount) + " - expira em " + minutes + " min. ",
                new ProxyHost.Action("[Copiar Pix]", ProxyHost.Action.Kind.COPY, p.brCode, "Copia o código Pix copia e cola"),
                new ProxyHost.Action("[Abrir checkout]", ProxyHost.Action.Kind.URL, p.url, p.url));
        host.message(player, "§7Pague pelo app do banco (Pix copia e cola) ou pelo checkout. O item chega assim que o pagamento for confirmado.");
    }

    private void listProducts(UUID player) {
        if (catalog.all().isEmpty()) {
            host.message(player, "§7Nenhum produto à venda ainda.");
            return;
        }
        host.message(player, "§6Produtos disponíveis:");
        for (Product p : catalog.all()) {
            host.actions(player, "§f " + p.name() + " - " + Money.format(p.price()) + " ",
                    new ProxyHost.Action("[/comprar " + p.sku() + "]", ProxyHost.Action.Kind.RUN, "/comprar " + p.sku(), "Comprar"));
        }
    }

    public List<String> complete(String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length <= 1) {
            String typed = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
            for (String s : catalog.skus()) if (s.startsWith(typed)) out.add(s);
            if (GIFT.startsWith(typed)) out.add(GIFT);
        }
        return out;
    }

    // ---- rivoo (console) ----

    /** {@code console}: veio do console do proxy (a chave nunca é aceita de um jogador). */
    public void admin(boolean console, String[] args, Consumer<String> reply) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("secret") || sub.equals("connect") || sub.equals("conectar")) {
            if (!console) {
                reply.accept("Use no console do proxy.");
                return;
            }
            if (sub.equals("secret")) {
                if (args.length < 2) {
                    reply.accept("Uso: rivoo secret <chave>");
                    return;
                }
                final String key = args[1];
                scheduler.async(() -> {
                    SecretConnector.Result r = connector.connect(key);
                    reply.accept(r instanceof SecretConnector.Connected
                            ? SecretConnector.connectedMessage(((SecretConnector.Connected) r).info())
                            : r instanceof SecretConnector.Rejected ? SecretConnector.REJECTED : SecretConnector.UNREACHABLE);
                });
                return;
            }
            pairing.start();
            reply.accept("Gerando código de pareamento; ele aparece no console em instantes.");
            return;
        }
        if (sub.equals("status") || sub.equals("pendentes")) {
            Optional<DeliveryEngine> e = holder.engine();
            if (!e.isPresent()) {
                reply.accept(pairing.statusLine().orElse(NOT_CONNECTED));
                return;
            }
            if (holder.info().isPresent()) reply.accept("Servidor: " + holder.info().get().serverName() + " · projeto " + holder.info().get().projectName());
            Snapshot s = e.get().snapshot();
            reply.accept(s.catalogLoaded() ? "Catálogo: " + s.products() + " produto(s)" : "Catálogo: carregando");
            if (e.get().revoked()) reply.accept("Chave revogada: pareie de novo (rivoo connect) ou rode rivoo secret <chave> no console.");
            reply.accept("Pix abertos: " + s.pending().size());
            return;
        }
        reply.accept("Uso: rivoo <status|secret <chave>|connect>");
    }

    // ---- montagem ----

    private String apiUrl() {
        return config.getProperty("api-url", "https://api.rivoo.gg");
    }

    private RivooApi clientFor(String key) {
        return new RivooClient(apiUrl(), key, host.pluginVersion());
    }

    private void announce(String message) {
        log.info(message);
        host.broadcastAdmins(message);
    }

    private DeliveryEngine engineFor(RivooApi api, PairingFlow.ServerFacts facts, PurchaseView view) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("gameVersion", facts.mcVersion());
        details.put("platform", host.platform());
        DeliveryConfig cfg = new DeliveryConfig(
                Duration.ofSeconds(Math.max(1, longOf("delivery.interval-seconds", 2))),
                (int) Math.min(30, Math.max(0, longOf("delivery.wait-seconds", 5))),
                Duration.ofSeconds(Math.max(3, longOf("polling.interval-seconds", 3))),
                Duration.ofSeconds(60), host.pluginVersion(), details);
        DeliveryEngine engine = new DeliveryEngine(api, store, catalog, scheduler, host.players(), host.commands(), view, cfg,
                new AckStore(host.dataFolder().resolve("acks.json"), log), log, Clock.systemUTC());
        engine.onRevoked(pairing::startIfIdle);
        return engine;
    }

    private long longOf(String key, long def) {
        try {
            return Long.parseLong(config.getProperty(key, String.valueOf(def)).trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private Properties loadConfig(Path file) {
        Properties p = new Properties();
        try {
            if (!Files.exists(file)) {
                J8.writeString(file, "# Conecte este proxy pelo painel da Rivoo: ao iniciar, o console mostra um código de 8 letras;\n"
                        + "# digite-o em Integrações → Servidores de jogo → Parear servidor. Não é preciso editar este arquivo.\n"
                        + "# api-url=https://api.rivoo.gg\n");
            }
            p.load(new java.io.StringReader(J8.readString(file)));
        } catch (IOException e) {
            log.warning("Falha lendo " + file.getFileName() + ": " + e.getMessage());
        }
        return p;
    }

    /** O Pix no proxy é só chat: pago, avisa; venceu, avisa. */
    private final class View implements PurchaseView {
        @Override
        public void paid(Purchase purchase, Product product) {
            host.message(purchase.playerId, "§aPagamento confirmado! Entregando " + product.name() + ".");
        }

        @Override
        public void expired(Purchase purchase, boolean replacedByNewer) {
            if (!replacedByNewer) host.message(purchase.playerId, "§cSeu Pix expirou. Use /comprar " + purchase.sku + " para gerar outro.");
        }

        @Override
        public void paidWhileOffline(Purchase purchase) {
        }
    }
}
