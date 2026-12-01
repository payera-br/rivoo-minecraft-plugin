package dev.rivoo.minecraft.core.api;

/**
 * Resultado de um comando executado, para o ack: ok, ou falhou com o motivo (aparece no painel como
 * "Entrega falhou", com o botão de tentar de novo). {@code output} é o que o servidor respondeu ao
 * comando (o painel mostra junto do resultado); null quando não deu para ler.
 */
public record AckResult(String id, boolean ok, String error, String output) {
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
        String reason = error == null || error.isBlank() ? "Falhou sem mensagem" : error;
        return new AckResult(id, false, reason.length() > 500 ? reason.substring(0, 500) : reason, cut(output));
    }

    private static String cut(String output) {
        if (output == null || output.isBlank()) return null;
        return output.length() > OUTPUT_MAX ? output.substring(0, OUTPUT_MAX) : output;
    }
}
