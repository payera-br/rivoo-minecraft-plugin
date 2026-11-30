package dev.rivoo.minecraft.core.delivery;

import dev.rivoo.minecraft.core.catalog.Product;
import dev.rivoo.minecraft.core.purchase.Purchase;

import java.util.List;

public sealed interface BuyResult {
    /** @param superseded Pix vencidos (na tolerância) do mesmo jogador que este substitui na tela. */
    record Created(Purchase purchase, Product product, List<Purchase> superseded) implements BuyResult {}

    record AlreadyPending(Purchase purchase, Product product) implements BuyResult {}

    /** Pedido sem pagamento (total zero): já está pago e a entrega chega pela fila de comandos. */
    record Free(Product product) implements BuyResult {}

    /**
     * A loja não recebe Pix agora (a Stripe dela não tem Pix ativo): o pedido existe e o jogador paga no
     * checkout da Rivoo, com o que a loja aceita (cartão). A entrega chega pela fila de comandos, como na loja web.
     */
    record PayOnSite(Product product, String checkoutUrl) implements BuyResult {}

    record UnknownProduct(String sku) implements BuyResult {}

    record Failed(String message) implements BuyResult {}
}
