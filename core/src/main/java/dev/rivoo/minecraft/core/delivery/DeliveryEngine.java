package dev.rivoo.minecraft.core.delivery;

import dev.rivoo.minecraft.core.J8;

import dev.rivoo.minecraft.core.api.AckResult;
import dev.rivoo.minecraft.core.api.AgentOrder;
import dev.rivoo.minecraft.core.api.ApiException;
import dev.rivoo.minecraft.core.api.CommandPage;
import dev.rivoo.minecraft.core.api.CommandRun;
import dev.rivoo.minecraft.core.api.OnlinePlayer;
import dev.rivoo.minecraft.core.api.Pending;
import dev.rivoo.minecraft.core.api.RivooApi;
import dev.rivoo.minecraft.core.catalog.Catalog;
import dev.rivoo.minecraft.core.catalog.Product;
import dev.rivoo.minecraft.core.platform.CommandRunner;
import dev.rivoo.minecraft.core.platform.Players;
import dev.rivoo.minecraft.core.platform.PurchaseView;
import dev.rivoo.minecraft.core.platform.Scheduler;
import dev.rivoo.minecraft.core.purchase.Purchase;
import dev.rivoo.minecraft.core.purchase.PurchaseStore;
import dev.rivoo.minecraft.core.purchase.State;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

/**
 * Todo o fluxo de dinheiro do plugin no protocolo do agente da Rivoo: catálogo, pedidos com Pix,
 * acompanhamento do pagamento (só para a tela do jogador) e a fila de comandos, que é quem entrega.
 * Não conhece o jogo: fala com ele pelas interfaces de {@code platform}.
 */
public final class DeliveryEngine {
    static final String STARTING = "A loja está iniciando. Tente em alguns segundos.";
    static final String NOT_GIFTABLE = "Este pacote não pode ser presenteado.";
    static final String IN_FLIGHT = "Já estamos gerando seu Pix.";
    static final String CREATE_FAILED = "Não foi possível gerar o Pix. Tente novamente.";

    final RivooApi api;
    final PurchaseStore store;
    final Catalog catalog;
    final Scheduler scheduler;
    final Players players;
    final CommandRunner commands;
    final PurchaseView view;
    final DeliveryConfig config;
    final Logger log;
    final Clock clock;

    static final Duration LOCAL_EXPIRY_GRACE = OrderPoller.EXPIRY_GRACE;
    static final Duration CATALOG_RELOAD = Duration.ofSeconds(60);

    public static final String REVOKED_MESSAGE =
            "Chave da Rivoo revogada ou inválida. Um código de pareamento novo aparece no console; ou rode: rivoo secret <chave>";
    private final AtomicBoolean revoked = new AtomicBoolean(false);

    private volatile boolean stopped;
    private volatile boolean catalogLoaded;
    private final Set<UUID> creating = ConcurrentHashMap.newKeySet();
    private final List<Scheduler.Task> tasks = new ArrayList<>();
    private CommandPoller poller;
    /** Runs executados cujo ack ainda não foi confirmado: se voltarem da fila, só recebem o ack guardado. */
    final AckStore acks;
    /** Quem está online (lido na thread do jogo a cada segundo), para a consulta da fila. */
    private volatile List<OnlinePlayer> online = J8.list();

    public DeliveryEngine(RivooApi api, PurchaseStore store, Catalog catalog, Scheduler scheduler, Players players,
                          CommandRunner commands, PurchaseView view, DeliveryConfig config, AckStore acks,
                          Logger log, Clock clock) {
        this.acks = acks;
        this.api = api;
        this.store = store;
        this.catalog = catalog;
        this.scheduler = scheduler;
        this.players = players;
        this.commands = commands;
        this.view = view;
        this.config = config;
        this.log = log;
        this.clock = clock;
    }

    /** Catálogo (recarga a cada 60 s), heartbeat, status dos Pix abertos e fila de comandos. */
    public synchronized void start() {
        scheduler.async(this::reloadCatalog);
        track(scheduler.repeatAsync(this::reloadCatalog, CATALOG_RELOAD));
        scheduler.async(this::heartbeat);
        track(scheduler.repeatAsync(this::heartbeat, config.heartbeatInterval()));
        track(scheduler.repeatSync(this::refreshOnline, Duration.ofSeconds(1)));
        scheduler.async(this::flushStoredAcks);
        poller = new CommandPoller(api, config.commandWaitSeconds(), scheduler, () -> online, this::runCommands,
                this::settle, this::forgetAcked, this::warnSlots, log, clock, this::markRevoked, this::flushStoredAcks);
        track(scheduler.repeatAsync(poller, config.commandInterval()));
        OrderPoller orders = new OrderPoller(api, store,
                p -> scheduler.sync(() -> confirmPaid(p)),
                p -> scheduler.sync(() -> view.expired(p, store.latestPendingOf(p.playerId).isPresent())),
                this::markRevoked, log, clock);
        track(scheduler.repeatAsync(orders, config.orderInterval()));
        track(scheduler.repeatSync(this::expireLocally, Duration.ofSeconds(1)));
        log.info("Entrega via fila de comandos da Rivoo");
    }

    public synchronized void stop() {
        stopped = true;
        if (poller != null) poller.stop();
        tasks.forEach(Scheduler.Task::cancel);
        tasks.clear();
    }

    /** Só testes. */
    public boolean stoppedForTest() {
        return stopped;
    }

    public boolean revoked() {
        return revoked.get();
    }

    private volatile Runnable onRevoked = () -> {};

    /** Chamado uma vez quando a chave é marcada revogada (o plugin começa o pareamento). */
    public void onRevoked(Runnable listener) {
        this.onRevoked = listener;
    }

    /** Chave revogada ou inválida: avisa uma vez (REVOKED_MESSAGE) e para catálogo e fila. */
    public void markRevoked() {
        if (revoked.compareAndSet(false, true)) {
            log.warning(REVOKED_MESSAGE);
            // Motor já trocado: o 401 veio de uma requisição antiga, a chave atual é outra.
            if (!stopped) onRevoked.run();
        }
    }

    /** Thread assíncrona. Falha mantém o catálogo anterior. */
    void reloadCatalog() {
        if (stopped || revoked.get()) return;
        try {
            List<Product> products = api.catalog();
            catalog.replace(products);
            if (!catalogLoaded) log.info("Catálogo carregado da Rivoo: " + products.size() + " produto(s)");
            catalogLoaded = true;
        } catch (ApiException e) {
            if (e.unauthorized()) markRevoked();
            else log.warning("Falha ao carregar o catálogo da Rivoo: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warning("Falha ao carregar o catálogo da Rivoo: " + e.getMessage());
        }
    }

    /** Thread assíncrona. Só informativo (versão e dados no painel): falha não muda nada. */
    void heartbeat() {
        if (stopped || revoked.get()) return;
        try {
            api.heartbeat(config.agentVersion(), config.details());
        } catch (ApiException e) {
            if (e.unauthorized()) markRevoked();
            else log.fine("Heartbeat recusado: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.fine("Heartbeat falhou: " + e.getMessage());
        }
    }

    static final Duration SLOTS_WARN_EVERY = Duration.ofMinutes(5);
    private final Map<UUID, Instant> slotsWarned = new ConcurrentHashMap<>();

    /** Thread do jogo. Quem tem comando esperando espaço no inventário (a Rivoo diz quem). */
    void warnSlots(List<CommandPage.SlotWait> waits) {
        Map<UUID, Integer> now = new java.util.HashMap<>();
        for (CommandPage.SlotWait w : waits) {
            UUID player = playerOf(new CommandRun("", "", w.uuid(), w.name(), true, w.requiredSlots()));
            if (player == null || !players.isOnline(player)) continue;
            warnSlots(player, w.requiredSlots());
            now.merge(player, w.requiredSlots(), Math::min);
        }
        needSlots = now;
    }

    /** Quem espera espaço no inventário (e quantos, no mínimo), da última consulta. */
    private volatile Map<UUID, Integer> needSlots = java.util.Collections.emptyMap();

    /** Avisa o jogador que falta espaço, no máximo uma vez a cada 5 minutos. */
    private void warnSlots(UUID player, int slots) {
        Instant now = clock.instant();
        Instant last = slotsWarned.get(player);
        if (last != null && last.plus(SLOTS_WARN_EVERY).isAfter(now)) return;
        slotsWarned.put(player, now);
        players.message(player, "§eLibere " + slots + " espaços no inventário para receber sua compra.");
    }

    /**
     * Thread do jogo, quando o jogador entra: busca o que está esperando por ele (fora da thread do
     * jogo) e avisa no chat. Falha só vai para o log. Se o aviso já pediu espaço, o aviso periódico
     * de espaço espera os 5 minutos de sempre.
     */
    public void announcePending(UUID player, String name) {
        scheduler.async(() -> {
            List<Pending> pending;
            try {
                pending = api.pending(player, name);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.fine("Não foi possível buscar as compras esperando: " + e.getMessage());
                return;
            }
            if (pending.isEmpty()) return;
            scheduler.sync(() -> {
                if (!players.isOnline(player)) return;
                int free = players.freeSlots(player);
                List<String> lines = PendingNotice.lines(pending, free);
                if (lines.isEmpty()) return;
                lines.forEach(line -> players.message(player, line));
                if (pending.stream().anyMatch(p -> p.requiredSlots() > free)) slotsWarned.put(player, clock.instant());
            });
        });
    }

    /**
     * Thread do jogo, quando um jogador entra: a fila é consultada de novo na hora com ele na lista, para
     * o que espera por ele chegar em segundos (não quando a consulta aberta vencer).
     */
    public void playerJoined() {
        refreshOnline();
        CommandPoller p = poller;
        if (p != null && !stopped && !revoked.get()) p.kick();
    }

    /** Thread do jogo. */
    void refreshOnline() {
        try {
            online = J8.copyOf(players.online());
        } catch (RuntimeException e) {
            log.fine("Falha ao ler os jogadores online: " + e);
            return;
        }
        CommandPoller current = poller;
        if (current != null) current.interruptIfDue();
        // Quem esperava espaço e liberou: a fila é consultada na hora (não quando a consulta aberta vencer).
        Map<UUID, Integer> waiting = needSlots;
        if (waiting.isEmpty()) return;
        for (OnlinePlayer p : online) {
            Integer need = waiting.get(p.uuid());
            if (need != null && p.freeSlots() >= need) {
                needSlots = java.util.Collections.emptyMap();
                CommandPoller poller = this.poller;
                if (poller != null && !stopped && !revoked.get()) poller.kick();
                return;
            }
        }
    }

    /**
     * Thread assíncrona. Acks que ficaram para trás (servidor reiniciou antes de confirmar), em lotes de
     * até {@link #ACK_MAX} (o limite da API por requisição): um lote que falha fica guardado e os outros
     * seguem.
     */
    void flushStoredAcks() {
        List<AckResult> stored = acks.all();
        if (stored.isEmpty() || stopped) return;
        for (List<AckResult> chunk : chunks(stored)) {
            if (stopped) return;
            try {
                forgetAcked(api.ackCommands(chunk));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.fine("Acks guardados ficam para a próxima consulta: " + e.getMessage());
            }
        }
    }

    /** Resultados por requisição de ack que a API aceita. */
    static final int ACK_MAX = 100;

    /** A lista em lotes de até {@link #ACK_MAX}, na ordem. */
    static List<List<AckResult>> chunks(List<AckResult> results) {
        List<List<AckResult>> out = new ArrayList<>();
        for (int i = 0; i < results.size(); i += ACK_MAX) out.add(results.subList(i, Math.min(results.size(), i + ACK_MAX)));
        return out;
    }

    /**
     * Thread do jogo. Executa os comandos prontos da Rivoo e devolve o resultado de cada um para o ack.
     * A Rivoo só manda o que dá para executar (jogador online e com espaço), mas o jogador pode ter saído
     * desde a consulta: aí não executa e não dá ack (fica na fila). Comando sem jogador nenhum (ex.:
     * enviado pelo painel) executa direto.
     */
    List<AckResult> runCommands(List<CommandRun> runs) {
        List<AckResult> ackable = new ArrayList<>();
        // Fail closed: while acks.json cannot be written nothing new runs (a restart would run it again).
        boolean canExecute = acks.healthy() || acks.retrySave();
        boolean reported = false;
        // One "arrived" message per (player, product) in a batch, even when the item runs several commands.
        Set<String> announced = ConcurrentHashMap.newKeySet();
        // Plugins with a command in this batch whose answer comes later: their next command waits.
        Set<String> answering = new java.util.HashSet<>();
        boolean deferred = false;
        for (CommandRun run : runs) {
            Optional<AckResult> done = acks.get(run.id());
            if (done.isPresent()) { // executado antes, mas o ack não chegou
                ackable.add(done.get());
                continue;
            }
            if (!canExecute) {
                if (!reported) {
                    log.severe("Execução de comandos interrompida: não foi possível gravar acks.json. Os comandos ficam na fila até o disco voltar.");
                    reported = true;
                }
                continue;
            }
            UUID player = playerOf(run);
            boolean online = player != null && players.isOnline(player);
            if (run.hasRecipient() && run.requireOnline() && !online) continue;
            if (run.requiredSlots() > 0 && run.hasRecipient()) {
                if (!online) continue;
                if (players.freeSlots(player) < run.requiredSlots()) {
                    warnSlots(player, run.requiredSlots());
                    continue; // sem ack: volta na próxima consulta
                }
            }
            String replier = commands.replier(run.command());
            if (replier != null && answering.contains(replier)) {
                deferred = true; // sem ack: vem na próxima consulta, logo depois deste ack
                continue;
            }
            CommandRunner.Outcome out = execute(run);
            AckResult result = ackOf(run, out);
            if (out.late() != null) {
                // Rodou; o resultado final (e o "chegou!") espera a resposta do plugin, antes do ack.
                if (replier != null) answering.add(replier);
                late.put(run.id(), new Late(run, player, announced, out.late()));
            } else if (result.ok()) {
                announce(player, run.product(), announced);
            }
            ackable.add(result); // it ran, so it is acked even if it could not be stored
            if (!acks.put(result)) canExecute = false; // the rest of the batch stays queued
        }
        CommandPoller p = poller;
        if (deferred && p != null) p.again();
        return ackable;
    }

    /**
     * Falha não se resolve repetindo sozinha: vai para a Rivoo como falha (o pedido mostra "Entrega
     * falhou" e o painel tenta de novo) e a fila segue.
     */
    private CommandRunner.Outcome execute(CommandRun run) {
        try {
            CommandRunner.Outcome out = commands.run(run.command());
            if (out == null) out = CommandRunner.Outcome.ok(null);
            if (out.error() == null) log.info("Comando executado: " + run.id() + " " + run.command());
            else log.warning("Comando falhou (" + run.id() + ", " + run.command() + "): " + out.error());
            return out;
        } catch (RuntimeException e) {
            log.warning("Comando falhou (" + run.id() + ", " + run.command() + "): " + e);
            // A causa mais funda diz o motivo ("Unknown item ..."); a de fora só diz que o comando estourou.
            Throwable root = e;
            while (root.getCause() != null && root.getCause() != root) root = root.getCause();
            String why = root.getMessage() != null ? root.getMessage() : e.getMessage();
            return CommandRunner.Outcome.failed(root.getClass().getSimpleName() + ": " + why, null);
        }
    }

    private static AckResult ackOf(CommandRun run, CommandRunner.Outcome out) {
        return out.error() == null ? AckResult.ok(run.id(), out.output()) : AckResult.failed(run.id(), out.error(), out.output());
    }

    /** Thread do jogo. "Seu X chegou!", uma vez por (jogador, produto) no lote. */
    private void announce(UUID player, String product, Set<String> announced) {
        if (product == null || player == null || !announced.add(player + "|" + product)) return;
        players.message(player, "§aSeu " + product + " chegou!");
    }

    /** Quanto o ack de um lote espera, no máximo, pelas respostas tardias. */
    static final Duration LATE_MAX = Duration.ofSeconds(5);

    /** Um comando que rodou e cujo plugin ainda vai responder. */
    private static final class Late {
        private final CommandRun run;
        private final UUID player;
        private final Set<String> announced;
        private final CompletableFuture<CommandRunner.Outcome> outcome;

        public Late(CommandRun run, UUID player, Set<String> announced, CompletableFuture<CommandRunner.Outcome> outcome) {
            this.run = run;
            this.player = player;
            this.announced = announced;
            this.outcome = outcome;
        }

        public CommandRun run() {
            return run;
        }

        public UUID player() {
            return player;
        }

        public Set<String> announced() {
            return announced;
        }

        public CompletableFuture<CommandRunner.Outcome> outcome() {
            return outcome;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Late)) return false;
            Late o = (Late) other;
            return java.util.Objects.equals(run, o.run) && java.util.Objects.equals(player, o.player) && java.util.Objects.equals(announced, o.announced) && java.util.Objects.equals(outcome, o.outcome);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(run, player, announced, outcome);
        }

        @Override
        public String toString() {
            return "Late[" + "run=" + run + ", " + "player=" + player + ", " + "announced=" + announced + ", " + "outcome=" + outcome + "]";
        }
    }

    private final Map<String, Late> late = new ConcurrentHashMap<>();

    /**
     * Thread assíncrona, antes do ack. Troca o resultado provisório dos comandos com resposta tardia
     * pelo final (esperando até {@link #LATE_MAX} pelo lote todo) e o grava em acks.json. Sem resposta a
     * tempo, vale o provisório: o comando rodou.
     */
    List<AckResult> settle(List<AckResult> ackable) {
        if (late.isEmpty()) return ackable;
        long deadline = System.nanoTime() + LATE_MAX.toNanos();
        List<AckResult> out = new ArrayList<>(ackable.size());
        for (AckResult r : ackable) {
            Late l = late.remove(r.id());
            if (l == null) {
                out.add(r);
                continue;
            }
            AckResult result = r;
            try {
                CommandRunner.Outcome o = l.outcome().get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
                if (o != null) result = ackOf(l.run(), o);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                log.fine("Sem resposta do plugin a tempo para " + r.id() + "; vale o resultado de quando rodou");
            }
            if (result != r) {
                acks.put(result);
                if (!result.ok()) log.warning("Comando falhou (" + r.id() + ", " + l.run().command() + "): " + result.error());
            }
            if (result.ok()) scheduler.sync(() -> announce(l.player(), l.run().product(), l.announced()));
            out.add(result);
        }
        return out;
    }

    void forgetAcked(List<String> runIds) {
        acks.forget(runIds);
    }

    /**
     * UUID do comando; sem ele (pedido da loja web com só o nick) ou com um UUID que nunca entra aqui (UUID
     * da Mojang num servidor offline-mode), o jogador online com esse nick.
     */
    private UUID playerOf(CommandRun run) {
        UUID uuid = run.recipientUuid();
        if (uuid != null && players.isOnline(uuid)) return uuid;
        if (run.recipientName() != null) {
            Optional<UUID> byName = players.onlineByName(run.recipientName());
            if (byName.isPresent()) return byName.get();
        }
        return uuid;
    }

    /** Thread do jogo. Pedido pago: tira o mapa e comemora; os comandos chegam pela fila. */
    private void confirmPaid(Purchase p) {
        try {
            if (players.isOnline(p.playerId)) view.paid(p, productFor(p));
            else view.paidWhileOffline(p);
        } catch (RuntimeException e) {
            log.warning("Falha ao avisar o jogador do pagamento de " + p.chargeId + ": " + e);
        }
    }

    /** O Pix vence antes do pedido: passado o vencimento (com tolerância), some da tela mesmo sem a API. */
    void expireLocally() {
        Instant now = clock.instant();
        for (Purchase p : store.inState(State.PENDING)) {
            if (now.isAfter(p.expiresAt.plus(LOCAL_EXPIRY_GRACE)) && store.transition(p, State.PENDING, State.EXPIRED)) {
                log.info("Expirado: " + p.chargeId);
                view.expired(p, store.latestPendingOf(p.playerId).isPresent());
            }
        }
    }

    /** Registra para cancelar no stop(). Criada depois do stop (thread assíncrona), já nasce cancelada. */
    synchronized Scheduler.Task track(Scheduler.Task task) {
        if (stopped) task.cancel();
        else tasks.add(task);
        return task;
    }

    /** Thread do jogo. O futuro completa na thread do jogo. */
    public CompletableFuture<BuyResult> buy(UUID playerId, String playerName, String sku) {
        return buy(playerId, playerName, sku, null);
    }

    /** {@code giftTo}: nick de outro jogador que recebe o pacote (null = o próprio comprador). */
    public CompletableFuture<BuyResult> buy(UUID playerId, String playerName, String sku, String giftTo) {
        if (!catalogLoaded) return CompletableFuture.completedFuture(new BuyResult.Failed(STARTING));
        Optional<Product> product = catalog.find(sku);
        if (!product.isPresent()) return CompletableFuture.completedFuture(new BuyResult.UnknownProduct(sku));
        if (giftTo != null && !product.get().giftable()) {
            return CompletableFuture.completedFuture(new BuyResult.Failed(NOT_GIFTABLE));
        }
        Optional<Purchase> open = store.latestPendingOf(playerId);
        if (open.isPresent()) {
            return CompletableFuture.completedFuture(new BuyResult.AlreadyPending(open.get(), productFor(open.get())));
        }
        if (!creating.add(playerId)) return CompletableFuture.completedFuture(new BuyResult.Failed(IN_FLIGHT));

        Product p = product.get();
        String idempotencyKey = UUID.randomUUID().toString();
        CompletableFuture<BuyResult> result = new CompletableFuture<>();
        try {
            scheduler.async(() -> {
            BuyResult outcome;
            try {
                // A Rivoo cobra o preço do produto (com regras e descontos); o plugin usa o total que voltou.
                AgentOrder order = api.createOrder(sku, playerId, playerName, giftTo, idempotencyKey);
                Product sold = new Product(p.sku(), p.name(), order.amount(), p.commands(), p.icon(), p.giftable());
                if (!order.payable()) {
                    if ("PAID".equals(order.status())) {
                        log.info("Pedido gratuito: " + order.id() + " (" + playerName + ", " + sku + ")");
                        outcome = new BuyResult.Free(sold);
                    } else if (order.checkoutUrl() != null && !"CANCELED".equals(order.status()) && !"EXPIRED".equals(order.status())) {
                        log.info("Pedido sem Pix, pago no site: " + order.id() + " (" + playerName + ", " + sku + ")");
                        outcome = new BuyResult.PayOnSite(sold, order.checkoutUrl());
                    } else {
                        log.warning("Pedido " + order.id() + " sem Pix (status " + order.status() + ")");
                        outcome = new BuyResult.Failed(CREATE_FAILED);
                    }
                } else {
                    Purchase purchase = store.newPurchase(order, playerId, playerName, sku);
                    List<Purchase> superseded = store.inState(State.PENDING).stream()
                            .filter(old -> old.playerId.equals(playerId)).collect(java.util.stream.Collectors.toList());
                    if (store.add(purchase)) {
                        log.info("Pedido criado: " + order.id() + " (" + playerName + ", " + sku + ")");
                        outcome = new BuyResult.Created(purchase, sold, superseded);
                    } else {
                        // Sem o registro local não há QR: o pedido fica órfão e vence sem pagamento.
                        log.warning("Pedido " + order.id() + " criado mas não gravado em disco; compra recusada");
                        outcome = new BuyResult.Failed(CREATE_FAILED);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                outcome = new BuyResult.Failed(CREATE_FAILED);
            } catch (ApiException e) {
                log.warning("Falha ao criar pedido para " + playerName + ": " + e.getMessage());
                if (e.unauthorized()) markRevoked();
                // 403/409/422 trazem um título em português feito para o comprador (ex.: "Loja indisponível no
                // momento", "Compra não permitida nesta loja").
                boolean forBuyer = (e.httpStatus == 403 || e.httpStatus == 409 || e.httpStatus == 422) && e.title != null;
                outcome = new BuyResult.Failed(forBuyer ? e.title : CREATE_FAILED);
            } catch (Exception e) {
                log.warning("Falha ao criar pedido para " + playerName + ": " + e.getMessage());
                outcome = new BuyResult.Failed(CREATE_FAILED);
            } finally {
                creating.remove(playerId);
            }
            BuyResult done = outcome;
            scheduler.sync(() -> result.complete(done));
            });
        } catch (RuntimeException e) {
            creating.remove(playerId);
            log.warning("Falha ao agendar criação de pedido: " + e);
            return CompletableFuture.completedFuture(new BuyResult.Failed(CREATE_FAILED));
        }
        return result;
    }

    public Snapshot snapshot() {
        return new Snapshot(catalogLoaded, catalog.all().size(), store.inState(State.PENDING));
    }

    public Product productFor(Purchase purchase) {
        return catalog.find(purchase.sku).orElseGet(() -> Product.fallback(purchase.sku, purchase.amount));
    }
}
