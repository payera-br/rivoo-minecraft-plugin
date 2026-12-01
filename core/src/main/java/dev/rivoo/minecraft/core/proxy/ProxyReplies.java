package dev.rivoo.minecraft.core.proxy;

import dev.rivoo.minecraft.core.platform.CommandRunner;
import dev.rivoo.minecraft.core.platform.Replies;

import java.util.List;

/** A resposta de um comando no proxy como resultado de entrega (mesma regra do servidor). */
public final class ProxyReplies {
    private static final int OUTPUT_MAX = 2000;

    private ProxyReplies() {
    }

    public static CommandRunner.Outcome read(List<String> lines) {
        String output = Replies.join(lines);
        if (output.length() > OUTPUT_MAX) output = output.substring(0, OUTPUT_MAX);
        String error = Replies.errorIn(lines);
        if (error == null) return CommandRunner.Outcome.ok(output);
        String first = error.trim().split("\\r?\\n", 2)[0];
        return CommandRunner.Outcome.failed("O proxy respondeu: " + (first.length() > 280 ? first.substring(0, 280) : first), output);
    }
}
