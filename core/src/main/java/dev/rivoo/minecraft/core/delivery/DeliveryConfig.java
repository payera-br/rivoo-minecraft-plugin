package dev.rivoo.minecraft.core.delivery;

import java.time.Duration;
import java.util.Map;

/**
 * @param commandWaitSeconds long-poll da fila de comandos (0..30): a API segura a consulta até ter comando.
 * @param orderInterval      intervalo entre consultas de status dos Pix abertos (uma por vez, em rodízio).
 * @param details            dados do servidor mandados no heartbeat (gameVersion, motd, port).
 */
public final class DeliveryConfig {
    private final Duration commandInterval;
    private final int commandWaitSeconds;
    private final Duration orderInterval;
    private final Duration heartbeatInterval;
    private final String agentVersion;
    private final Map<String, Object> details;

    public DeliveryConfig(Duration commandInterval, int commandWaitSeconds, Duration orderInterval, Duration heartbeatInterval, String agentVersion, Map<String, Object> details) {
        this.commandInterval = commandInterval;
        this.commandWaitSeconds = commandWaitSeconds;
        this.orderInterval = orderInterval;
        this.heartbeatInterval = heartbeatInterval;
        this.agentVersion = agentVersion;
        this.details = details;
    }

    public Duration commandInterval() {
        return commandInterval;
    }

    public int commandWaitSeconds() {
        return commandWaitSeconds;
    }

    public Duration orderInterval() {
        return orderInterval;
    }

    public Duration heartbeatInterval() {
        return heartbeatInterval;
    }

    public String agentVersion() {
        return agentVersion;
    }

    public Map<String, Object> details() {
        return details;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof DeliveryConfig)) return false;
        DeliveryConfig o = (DeliveryConfig) other;
        return java.util.Objects.equals(commandInterval, o.commandInterval) && commandWaitSeconds == o.commandWaitSeconds && java.util.Objects.equals(orderInterval, o.orderInterval) && java.util.Objects.equals(heartbeatInterval, o.heartbeatInterval) && java.util.Objects.equals(agentVersion, o.agentVersion) && java.util.Objects.equals(details, o.details);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(commandInterval, commandWaitSeconds, orderInterval, heartbeatInterval, agentVersion, details);
    }

    @Override
    public String toString() {
        return "DeliveryConfig[" + "commandInterval=" + commandInterval + ", " + "commandWaitSeconds=" + commandWaitSeconds + ", " + "orderInterval=" + orderInterval + ", " + "heartbeatInterval=" + heartbeatInterval + ", " + "agentVersion=" + agentVersion + ", " + "details=" + details + "]";
    }
}
