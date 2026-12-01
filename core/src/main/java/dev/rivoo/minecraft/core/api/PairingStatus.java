package dev.rivoo.minecraft.core.api;

/** {@code GET /v1/agent/pairings/current}. claimed = o dono usou o código no painel. */
public final class PairingStatus {
    private final boolean claimed;
    private final String connectionName;
    private final String projectName;

    public PairingStatus(boolean claimed, String connectionName, String projectName) {
        this.claimed = claimed;
        this.connectionName = connectionName;
        this.projectName = projectName;
    }

    public boolean claimed() {
        return claimed;
    }

    public String connectionName() {
        return connectionName;
    }

    public String projectName() {
        return projectName;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof PairingStatus)) return false;
        PairingStatus o = (PairingStatus) other;
        return claimed == o.claimed && java.util.Objects.equals(connectionName, o.connectionName) && java.util.Objects.equals(projectName, o.projectName);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(claimed, connectionName, projectName);
    }

    @Override
    public String toString() {
        return "PairingStatus[" + "claimed=" + claimed + ", " + "connectionName=" + connectionName + ", " + "projectName=" + projectName + "]";
    }

    public static final PairingStatus PENDING = new PairingStatus(false, null, null);
}
