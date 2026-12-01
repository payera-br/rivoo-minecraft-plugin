package dev.rivoo.minecraft.core.platform;

import dev.rivoo.minecraft.core.J8;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Lê o que o servidor respondeu a um comando de entrega. Comando de plugin não diz se deu certo:
 * "eco give Fulano 1000" de um jogador que o Essentials nunca viu responde "Error: Player not found."
 * e o servidor trata como executado. Uma resposta que é claramente erro vira falha de entrega (o
 * lojista é avisado e pode reenviar); o resto só vai junto para o painel.
 */
public final class Replies {
    private static final Pattern COLOR = Pattern.compile("(?i)§[0-9a-fk-orx]|\u001B\\[[0-9;]*m");
    /**
     * Erro em vermelho no começo da linha: código legado (§c, §4) ou a cor ANSI em que o console do
     * servidor converte esses códigos: 31/91 (às vezes com negrito antes ou depois) ou, nos consoles com
     * cor de 24 bits (Paper 1.16+), o RGB exato do §c (255,85,85) e do §4 (170,0,0).
     */
    private static final Pattern RED_START = Pattern.compile(
            "^(?:(?:§[lnmok])*§[c4]|(?:\u001B\\[[0-9;]*m)*\u001B\\[(?:(?![0-9;]*38;2;)(?:[0-9]+;)*(?:31|91)(?:;[0-9]+)*|(?:[0-9]+;)*38;2;(?:255;85;85|170;0;0)(?:;[0-9]+)*)m)",
            Pattern.CASE_INSENSITIVE);
    private static final List<String> STARTS = J8.list("error", "erro:", "erro ", "[error]", "usage:", "uso:", "unknown or incomplete command",
            // Minecraft 1.13+ sem cor no console: o erro no começo da linha.
            "unknown item '", "no entity was found", "no player was found", "incorrect argument for command");
    private static final List<String> HAS = J8.list(
            "player not found", "user not found", "could not be found", "unknown player", "no player was found",
            "jogador não encontrado", "jogador nao encontrado", "não foi encontrado", "nao foi encontrado",
            "unknown or incomplete command", "você não tem permissão", "you do not have permission",
            "you don't have permission", "i'm sorry, but you do not have permission",
            // Minecraft até o 1.12.
            "there is no such item", "that player cannot be found", "an unknown error occurred while attempting to perform this command",
            // Minecraft 1.13+ quando o console não tem cor (painéis de hospedagem): o "<--[HERE]" que todo
            // erro de sintaxe do jogo traz.
            "<--[here]");

    private Replies() {
    }

    /** Sem as cores (§x e ANSI). */
    public static String plain(String line) {
        return line == null ? "" : J8.strip(COLOR.matcher(line).replaceAll(""));
    }

    /** A primeira linha que é erro (sem cores), ou null. */
    public static String errorIn(List<String> raw) {
        for (String r : raw) {
            if (r == null) continue;
            String line = plain(r);
            if (line.isEmpty() || line.contains(" issued server command: ")) continue;
            if (RED_START.matcher(J8.strip(r)).find()) return line;
            String low = line.toLowerCase(Locale.ROOT);
            for (String s : STARTS) if (low.startsWith(s)) return line;
            for (String s : HAS) if (low.contains(s)) return line;
        }
        return null;
    }

    /** As linhas sem cores, uma por linha (o eco do comando no log fica de fora). */
    public static String join(List<String> raw) {
        StringBuilder sb = new StringBuilder();
        for (String r : raw) {
            String line = plain(r);
            if (line.isEmpty() || line.contains(" issued server command: ")) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(line);
        }
        return sb.toString();
    }
}
