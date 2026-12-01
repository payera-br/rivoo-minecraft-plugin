package dev.rivoo.minecraft.core.api;

import java.time.Instant;

/**
 * Pedido criado no jogo ({@code POST /v1/agent/orders}) com o Pix já iniciado.
 *
 * @param amount  total cobrado, em centavos (o preço vem sempre da Rivoo).
 * @param brCode  Pix copia e cola; null quando não há pagamento (pedido gratuito, já pago).
 * @param checkoutUrl página de pagamento da Rivoo (alternativa ao QR).
 * @param expiresAt vencimento do Pix; null sem pagamento.
 */
public final class AgentOrder {
    private final String id;
    private final String status;
    private final int amount;
    private final String brCode;
    private final String checkoutUrl;
    private final Instant expiresAt;

    public AgentOrder(String id, String status, int amount, String brCode, String checkoutUrl, Instant expiresAt) {
        this.id = id;
        this.status = status;
        this.amount = amount;
        this.brCode = brCode;
        this.checkoutUrl = checkoutUrl;
        this.expiresAt = expiresAt;
    }

    public String id() {
        return id;
    }

    public String status() {
        return status;
    }

    public int amount() {
        return amount;
    }

    public String brCode() {
        return brCode;
    }

    public String checkoutUrl() {
        return checkoutUrl;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof AgentOrder)) return false;
        AgentOrder o = (AgentOrder) other;
        return java.util.Objects.equals(id, o.id) && java.util.Objects.equals(status, o.status) && amount == o.amount && java.util.Objects.equals(brCode, o.brCode) && java.util.Objects.equals(checkoutUrl, o.checkoutUrl) && java.util.Objects.equals(expiresAt, o.expiresAt);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(id, status, amount, brCode, checkoutUrl, expiresAt);
    }

    @Override
    public String toString() {
        return "AgentOrder[" + "id=" + id + ", " + "status=" + status + ", " + "amount=" + amount + ", " + "brCode=" + brCode + ", " + "checkoutUrl=" + checkoutUrl + ", " + "expiresAt=" + expiresAt + "]";
    }

    public boolean payable() {
        return brCode != null && expiresAt != null;
    }
}
