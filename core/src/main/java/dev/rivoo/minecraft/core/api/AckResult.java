package dev.rivoo.minecraft.core.api;

import dev.rivoo.minecraft.core.J8;

/**
 * Resultado de um comando executado, para o ack: ok, ou falhou com o motivo (aparece no painel como
 * "Entrega falhou", com o botão de tentar de novo). {@code output} é o que o servidor respondeu ao
 * comando (o painel mostra junto do resultado); null quando não deu para ler.
 */
public final class AckResult {
    private final String id;
    private final boolean ok;
    private final String error;
    private final String output;

    public AckResult(String id, boolean ok, String error, String output) {
        this.id = id;
        this.ok = ok;
        this.error = error;
        this.output = output;
    }

    public String id() {
        return id;
    }

    public boolean ok() {
        return ok;
    }

    public String error() {
        return error;
    }

    public String output() {
        return output;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof AckResult)) return false;
        AckResult o = (AckResult) other;
        return java.util.Objects.equals(id, o.id) && ok == o.ok && java.util.Objects.equals(error, o.error) && java.util.Objects.equals(output, o.output);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(id, ok, error, output);
    }

    @Override
    public String toString() {
        return "AckResult[" + "id=" + id + ", " + "ok=" + ok + ", " + "error=" + error + ", " + "output=" + output + "]";
    }

    static final int OUTPUT_MAX = 2000;

    public static AckResult ok(String id) {
        return ok(id, null);
    }

    public static AckResult ok(String id, String output) {
        return new AckResult(id, true, null, cut(output));
    }

    public static AckResult failed(String id, String error) {
        return failed(id, error, null);
    }

    public static AckResult failed(String id, String error, String output) {
        String reason = error == null || J8.isBlank(error) ? "Falhou sem mensagem" : error;
        return new AckResult(id, false, reason.length() > 500 ? reason.substring(0, 500) : reason, cut(output));
    }

    private static String cut(String output) {
        if (output == null || J8.isBlank(output)) return null;
        return output.length() > OUTPUT_MAX ? output.substring(0, OUTPUT_MAX) : output;
    }
}
