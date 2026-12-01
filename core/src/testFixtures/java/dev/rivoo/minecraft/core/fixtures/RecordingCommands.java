package dev.rivoo.minecraft.core.fixtures;

import dev.rivoo.minecraft.core.platform.CommandRunner;

import java.util.ArrayList;
import java.util.List;

public final class RecordingCommands implements CommandRunner {
    public final List<String> ran = new ArrayList<>();
    /** When true the server "does not recognize" the command. */
    public boolean fail;
    /** When set, the game answers with this error (a vanilla command that failed). */
    public String gameError;

    /** What the server "answers" to every command (the panel shows it). */
    public String output;

    @Override public Outcome run(String command) {
        ran.add(command);
        if (fail) return Outcome.failed("O servidor não reconheceu o comando: " + command, null);
        return gameError == null ? Outcome.ok(output) : Outcome.failed(gameError, output);
    }
}
