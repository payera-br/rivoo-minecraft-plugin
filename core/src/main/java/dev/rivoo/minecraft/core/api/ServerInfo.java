package dev.rivoo.minecraft.core.api;

/**
 * Conexão dona da chave ({@code GET /v1/agent/connection}): o servidor como aparece no painel.
 *
 * @param minAgentVersion versão mínima do plugin que a Rivoo aceita; null se a API não informar.
 */
public final class ServerInfo {
    private final String serverId;
    private final String serverName;
    private final String projectName;
    private final String minAgentVersion;

    public ServerInfo(String serverId, String serverName, String projectName, String minAgentVersion) {
        this.serverId = serverId;
        this.serverName = serverName;
        this.projectName = projectName;
        this.minAgentVersion = minAgentVersion;
    }

    public String serverId() {
        return serverId;
    }

    public String serverName() {
        return serverName;
    }

    public String projectName() {
        return projectName;
    }

    public String minAgentVersion() {
        return minAgentVersion;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof ServerInfo)) return false;
        ServerInfo o = (ServerInfo) other;
        return java.util.Objects.equals(serverId, o.serverId) && java.util.Objects.equals(serverName, o.serverName) && java.util.Objects.equals(projectName, o.projectName) && java.util.Objects.equals(minAgentVersion, o.minAgentVersion);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(serverId, serverName, projectName, minAgentVersion);
    }

    @Override
    public String toString() {
        return "ServerInfo[" + "serverId=" + serverId + ", " + "serverName=" + serverName + ", " + "projectName=" + projectName + ", " + "minAgentVersion=" + minAgentVersion + "]";
    }

    /** true se {@code version} (ex.: 1.0.0) é mais antiga que a mínima. Versão ilegível nunca bloqueia. */
    public boolean outdated(String version) {
        if (minAgentVersion == null || version == null) return false;
        String[] a = version.split("[.-]");
        String[] b = minAgentVersion.split("[.-]");
        for (int i = 0; i < Math.min(3, Math.max(a.length, b.length)); i++) {
            int x = part(a, i);
            int y = part(b, i);
            if (x < 0 || y < 0) return false;
            if (x != y) return x < y;
        }
        return false;
    }

    private static int part(String[] parts, int i) {
        if (i >= parts.length) return 0;
        try {
            return Integer.parseInt(parts[i]);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
