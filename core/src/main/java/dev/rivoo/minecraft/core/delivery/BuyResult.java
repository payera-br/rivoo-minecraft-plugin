package dev.rivoo.minecraft.core.delivery;

import dev.rivoo.minecraft.core.catalog.Product;
import dev.rivoo.minecraft.core.purchase.Purchase;

import java.util.List;

public interface BuyResult {
    /** @param superseded Pix vencidos (na tolerância) do mesmo jogador que este substitui na tela. */
    static final class Created implements BuyResult  {
        private final Purchase purchase;
        private final Product product;
        private final List<Purchase> superseded;

        public Created(Purchase purchase, Product product, List<Purchase> superseded) {
            this.purchase = purchase;
            this.product = product;
            this.superseded = superseded;
        }

        public Purchase purchase() {
            return purchase;
        }

        public Product product() {
            return product;
        }

        public List<Purchase> superseded() {
            return superseded;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Created)) return false;
            Created o = (Created) other;
            return java.util.Objects.equals(purchase, o.purchase) && java.util.Objects.equals(product, o.product) && java.util.Objects.equals(superseded, o.superseded);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(purchase, product, superseded);
        }

        @Override
        public String toString() {
            return "Created[" + "purchase=" + purchase + ", " + "product=" + product + ", " + "superseded=" + superseded + "]";
        }
    }

    static final class AlreadyPending implements BuyResult  {
        private final Purchase purchase;
        private final Product product;

        public AlreadyPending(Purchase purchase, Product product) {
            this.purchase = purchase;
            this.product = product;
        }

        public Purchase purchase() {
            return purchase;
        }

        public Product product() {
            return product;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof AlreadyPending)) return false;
            AlreadyPending o = (AlreadyPending) other;
            return java.util.Objects.equals(purchase, o.purchase) && java.util.Objects.equals(product, o.product);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(purchase, product);
        }

        @Override
        public String toString() {
            return "AlreadyPending[" + "purchase=" + purchase + ", " + "product=" + product + "]";
        }
    }

    /** Pedido sem pagamento (total zero): já está pago e a entrega chega pela fila de comandos. */
    static final class Free implements BuyResult  {
        private final Product product;

        public Free(Product product) {
            this.product = product;
        }

        public Product product() {
            return product;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Free)) return false;
            Free o = (Free) other;
            return java.util.Objects.equals(product, o.product);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(product);
        }

        @Override
        public String toString() {
            return "Free[" + "product=" + product + "]";
        }
    }

    /**
     * A loja não recebe Pix agora (a Stripe dela não tem Pix ativo): o pedido existe e o jogador paga no
     * checkout da Rivoo, com o que a loja aceita (cartão). A entrega chega pela fila de comandos, como na loja web.
     */
    static final class PayOnSite implements BuyResult  {
        private final Product product;
        private final String checkoutUrl;

        public PayOnSite(Product product, String checkoutUrl) {
            this.product = product;
            this.checkoutUrl = checkoutUrl;
        }

        public Product product() {
            return product;
        }

        public String checkoutUrl() {
            return checkoutUrl;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof PayOnSite)) return false;
            PayOnSite o = (PayOnSite) other;
            return java.util.Objects.equals(product, o.product) && java.util.Objects.equals(checkoutUrl, o.checkoutUrl);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(product, checkoutUrl);
        }

        @Override
        public String toString() {
            return "PayOnSite[" + "product=" + product + ", " + "checkoutUrl=" + checkoutUrl + "]";
        }
    }

    static final class UnknownProduct implements BuyResult  {
        private final String sku;

        public UnknownProduct(String sku) {
            this.sku = sku;
        }

        public String sku() {
            return sku;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof UnknownProduct)) return false;
            UnknownProduct o = (UnknownProduct) other;
            return java.util.Objects.equals(sku, o.sku);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(sku);
        }

        @Override
        public String toString() {
            return "UnknownProduct[" + "sku=" + sku + "]";
        }
    }

    static final class Failed implements BuyResult  {
        private final String message;

        public Failed(String message) {
            this.message = message;
        }

        public String message() {
            return message;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Failed)) return false;
            Failed o = (Failed) other;
            return java.util.Objects.equals(message, o.message);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(message);
        }

        @Override
        public String toString() {
            return "Failed[" + "message=" + message + "]";
        }
    }
}
