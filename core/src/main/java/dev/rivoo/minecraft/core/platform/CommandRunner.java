package dev.rivoo.minecraft.core.platform;

import dev.rivoo.minecraft.core.J8;

import java.util.concurrent.CompletableFuture;

public interface CommandRunner {
    /**
     * Thread do jogo. O que aconteceu com o comando: {@link Outcome#error()} null = rodou; senão o motivo
     * da falha (o servidor não reconheceu o comando, ou ele respondeu com erro: "No player was found",
     * "Error: Player not found"…). {@link Outcome#output()} é o que o servidor respondeu durante o
     * comando, quando deu para ler (vai para o painel junto com o resultado).
     * <p>
     * {@link Outcome#late()} não nulo: o comando rodou, mas o plugin dono dele responde depois, em outra
     * thread (o LuckPerms). O futuro completa com o resultado final, já com a resposta tardia, fora da
     * thread do jogo; o ack espera por ele.
     */
    Outcome run(String command);

    /**
     * Quem responde ao comando (o plugin dono dele), quando a resposta pode chegar depois; null quando
     * não. Num mesmo lote só um comando com resposta tardia por plugin roda: a resposta de dois juntos não
     * teria dono certo. Os outros voltam na consulta seguinte.
     */
    default String replier(String command) {
        return null;
    }

    static final class Outcome {
        private final String error;
        private final String output;
        private final CompletableFuture<Outcome> late;

        public Outcome(String error, String output, CompletableFuture<Outcome> late) {
            this.error = error;
            this.output = output;
            this.late = late;
        }

        public String error() {
            return error;
        }

        public String output() {
            return output;
        }

        public CompletableFuture<Outcome> late() {
            return late;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Outcome)) return false;
            Outcome o = (Outcome) other;
            return java.util.Objects.equals(error, o.error) && java.util.Objects.equals(output, o.output) && java.util.Objects.equals(late, o.late);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(error, output, late);
        }

        @Override
        public String toString() {
            return "Outcome[" + "error=" + error + ", " + "output=" + output + ", " + "late=" + late + "]";
        }

        public Outcome(String error, String output) {
            this(error, output, null);
        }

        public static Outcome ok(String output) {
            return new Outcome(null, blankToNull(output));
        }

        public static Outcome failed(String error, String output) {
            return new Outcome(error, blankToNull(output));
        }

        /** Rodou e respondeu {@code now}; o resultado final vem em {@code late}. */
        public static Outcome later(Outcome now, CompletableFuture<Outcome> late) {
            return new Outcome(now.error(), now.output(), late);
        }

        private static String blankToNull(String s) {
            return s == null || J8.isBlank(s) ? null : s;
        }
    
    }
}
