package dev.rivoo.minecraft.core.platform;

public interface CommandRunner {
    /**
     * Thread do jogo. O que aconteceu com o comando: {@link Outcome#error()} null = rodou; senão o motivo
     * da falha (o servidor não reconheceu o comando, ou ele respondeu com erro: "No player was found",
     * "Error: Player not found"…). {@link Outcome#output()} é o que o servidor respondeu durante o
     * comando, quando deu para ler (vai para o painel junto com o resultado).
     */
    Outcome run(String command);

    record Outcome(String error, String output) {
        public static Outcome ok(String output) {
            return new Outcome(null, blankToNull(output));
        }

        public static Outcome failed(String error, String output) {
            return new Outcome(error, blankToNull(output));
        }

        private static String blankToNull(String s) {
            return s == null || s.isBlank() ? null : s;
        }
    }
}
