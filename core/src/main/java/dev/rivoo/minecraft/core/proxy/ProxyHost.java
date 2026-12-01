package dev.rivoo.minecraft.core.proxy;

import dev.rivoo.minecraft.core.platform.CommandRunner;
import dev.rivoo.minecraft.core.platform.Players;

import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * O que cada proxy (Velocity, BungeeCord) dá ao plugin. Proxy não tem mundo nem inventário: a entrega
 * roda comandos no console do proxy (LuckPerms da rede, por exemplo) e quem está online vale para a
 * rede inteira; o Pix vai por chat.
 */
public interface ProxyHost {
    Path dataFolder();

    Logger log();

    /** "velocity" ou "bungeecord". */
    String platform();

    /** Versão do proxy (vai para o painel). */
    String proxyVersion();

    String pluginVersion();

    Players players();

    CommandRunner commands();

    /** Mensagem com cores (§). */
    void message(UUID player, String text);

    /** Uma linha com partes clicáveis. */
    void actions(UUID player, String prefix, Action... actions);

    /** Para todo operador/admin online (pareamento). */
    void broadcastAdmins(String text);

    final class Action {
        public enum Kind { COPY, URL, RUN }

        public final String label;
        public final Kind kind;
        public final String value;
        public final String hover;

        public Action(String label, Kind kind, String value, String hover) {
            this.label = label;
            this.kind = kind;
            this.value = value;
            this.hover = hover;
        }
    }
}
