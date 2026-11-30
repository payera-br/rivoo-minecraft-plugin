package dev.rivoo.minecraft.core.delivery;

import dev.rivoo.minecraft.core.api.AgentOrder;
import dev.rivoo.minecraft.core.catalog.Catalog;
import dev.rivoo.minecraft.core.catalog.Product;
import dev.rivoo.minecraft.core.fixtures.CapturingLog;
import dev.rivoo.minecraft.core.fixtures.FakePlayers;
import dev.rivoo.minecraft.core.fixtures.ManualScheduler;
import dev.rivoo.minecraft.core.fixtures.MutableClock;
import dev.rivoo.minecraft.core.fixtures.RecordingCommands;
import dev.rivoo.minecraft.core.fixtures.RecordingView;
import dev.rivoo.minecraft.core.purchase.PurchaseStore;
import dev.rivoo.minecraft.core.purchase.State;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Loja sem Pix ativo: a Rivoo devolve o pedido sem QR e com o link do checkout. */
class PayOnSiteTest {
    @TempDir Path dir;

    private BuyResult buy(AgentOrder answer) throws Exception {
        CapturingLog log = new CapturingLog();
        MutableClock clock = new MutableClock(Instant.parse("2026-11-30T12:00:00Z"));
        PurchaseStore store = new PurchaseStore(dir.resolve("p.json"), log.logger, clock);
        DeliveryAcksTest.FakeApi api = new DeliveryAcksTest.FakeApi() {
            @Override public List<Product> catalog() { return List.of(new Product("vip", "VIP", 1500, List.of(), null, false)); }
            @Override public AgentOrder createOrder(String s, UUID p, String n, String g, String k) { return answer; }
        };
        DeliveryConfig config = new DeliveryConfig(Duration.ofSeconds(1), 0, Duration.ofSeconds(5), Duration.ofSeconds(60), "test", Map.of());
        DeliveryEngine engine = new DeliveryEngine(api, store, new Catalog(List.of()), new ManualScheduler(), new FakePlayers(),
                new RecordingCommands(), new RecordingView(), config, new AckStore(dir.resolve("acks.json"), log.logger), log.logger, clock);
        engine.reloadCatalog();
        BuyResult result = engine.buy(UUID.randomUUID(), "Steve", "vip").get();
        assertThat(store.inState(State.PENDING)).isEmpty();
        return result;
    }

    @Test
    void anOrderWithoutPixShowsTheCheckoutLink() throws Exception {
        BuyResult r = buy(new AgentOrder("ord_1", "OPEN", 1500, null, "https://rivoo.gg/pay/ord_1", null));
        assertThat(r).isInstanceOfSatisfying(BuyResult.PayOnSite.class, s -> {
            assertThat(s.checkoutUrl()).isEqualTo("https://rivoo.gg/pay/ord_1");
            assertThat(s.product().price()).isEqualTo(1500);
        });
    }

    @Test
    void aCanceledOrderIsStillAFailure() throws Exception {
        assertThat(buy(new AgentOrder("ord_2", "CANCELED", 1500, null, "https://rivoo.gg/pay/ord_2", null)))
                .isInstanceOf(BuyResult.Failed.class);
    }
}
