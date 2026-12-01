package dev.rivoo.minecraft.core.api;

import java.time.Instant;

/** Código de pareamento ({@code POST /v1/agent/pairings}), já no formato ABCD-EFGH. */
public final class PairingTicket {
    private final String code;
    private final Instant expiresAt;
    private final int pollSeconds;

    public PairingTicket(String code, Instant expiresAt, int pollSeconds) {
        this.code = code;
        this.expiresAt = expiresAt;
        this.pollSeconds = pollSeconds;
    }

    public String code() {
        return code;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    public int pollSeconds() {
        return pollSeconds;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof PairingTicket)) return false;
        PairingTicket o = (PairingTicket) other;
        return java.util.Objects.equals(code, o.code) && java.util.Objects.equals(expiresAt, o.expiresAt) && pollSeconds == o.pollSeconds;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(code, expiresAt, pollSeconds);
    }

    @Override
    public String toString() {
        return "PairingTicket[" + "code=" + code + ", " + "expiresAt=" + expiresAt + ", " + "pollSeconds=" + pollSeconds + "]";
    }
}
