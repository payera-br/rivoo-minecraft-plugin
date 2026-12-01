package dev.rivoo.minecraft.core.connect;

import dev.rivoo.minecraft.core.api.ApiException;
import dev.rivoo.minecraft.core.api.RivooApi;
import dev.rivoo.minecraft.core.api.RivooClient;
import dev.rivoo.minecraft.core.api.ServerInfo;

import java.io.IOException;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * rivoo secret (chave rck_ criada no painel) e o fim do pareamento: valida a chave na Rivoo
 * ({@code GET /v1/agent/connection}), grava e só então troca o motor. Bloqueante.
 */
public final class SecretConnector {
    public static final String REJECTED = "Chave inválida ou revogada (a chave começa com rck_); gere outra no painel.";
    public static final String UNREACHABLE = "Não foi possível falar com a Rivoo; nada mudou.";

    public interface Result {}
    public static final class Connected implements Result  {
        private final ServerInfo info;

        public Connected(ServerInfo info) {
            this.info = info;
        }

        public ServerInfo info() {
            return info;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Connected)) return false;
            Connected o = (Connected) other;
            return java.util.Objects.equals(info, o.info);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(info);
        }

        @Override
        public String toString() {
            return "Connected[" + "info=" + info + "]";
        }
    }
    public static final class Rejected implements Result  {

        public Rejected() {
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Rejected;
        }

        @Override
        public int hashCode() {
            return Rejected.class.hashCode();
        }

        @Override
        public String toString() {
            return "Rejected[]";
        }
    }
    public static final class Unreachable implements Result  {

        public Unreachable() {
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Unreachable;
        }

        @Override
        public int hashCode() {
            return Unreachable.class.hashCode();
        }

        @Override
        public String toString() {
            return "Unreachable[]";
        }
    }

    private final Function<String, RivooApi> apiFor;
    private final KeyFile keyFile;
    private final BiConsumer<RivooApi, ServerInfo> onConnected;

    public SecretConnector(Function<String, RivooApi> apiFor, KeyFile keyFile,
                           BiConsumer<RivooApi, ServerInfo> onConnected) {
        this.apiFor = apiFor;
        this.keyFile = keyFile;
        this.onConnected = onConnected;
    }

    public static String connectedMessage(ServerInfo info) {
        return "Conectado: " + info.serverName() + " · projeto " + info.projectName();
    }

    public Result connect(String rawKey) {
        String key = rawKey == null ? "" : rawKey.trim();
        if (!key.startsWith(RivooClient.KEY_PREFIX)) return new Rejected();
        RivooApi api = apiFor.apply(key);
        ServerInfo info;
        try {
            info = api.connection();
        } catch (ApiException e) {
            if (e.unauthorized()) return new Rejected();
            return new Unreachable();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Unreachable();
        } catch (IOException e) {
            return new Unreachable();
        }
        try {
            keyFile.write(key);
        } catch (IOException e) {
            return new Unreachable();
        }
        onConnected.accept(api, info);
        return new Connected(info);
    }
}
