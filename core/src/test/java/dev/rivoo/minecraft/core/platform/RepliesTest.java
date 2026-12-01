package dev.rivoo.minecraft.core.platform;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RepliesTest {
    @Test
    void pluginErrorsAreFailures() {
        assertThat(Replies.errorIn(List.of("§4Error:§c Player not found."))).isEqualTo("Error: Player not found.");
        assertThat(Replies.errorIn(List.of("\u001B[31mError:\u001B[31m Player not found.\u001B[0m"))).isEqualTo("Error: Player not found.");
        assertThat(Replies.errorIn(List.of("[LP] A user for Fulano could not be found."))).isNotNull();
        assertThat(Replies.errorIn(List.of("Usage: /eco <give|take|set|reset> <player> <amount>"))).isNotNull();
        assertThat(Replies.errorIn(List.of("§cKit inexistente."))).isEqualTo("Kit inexistente.");
        assertThat(Replies.errorIn(List.of("Jogador não encontrado!"))).isNotNull();
        assertThat(Replies.errorIn(List.of("\u001B[0;31;1mKit inexistente.\u001B[m"))).isEqualTo("Kit inexistente.");
        assertThat(Replies.errorIn(List.of("\u001B[91mSem saldo."))).isEqualTo("Sem saldo.");
    }

    @Test
    void normalRepliesAreNot() {
        assertThat(Replies.errorIn(List.of("§a$1,000 added to Gustaaaaaaaaa account. New balance: $1,000"))).isNull();
        assertThat(Replies.errorIn(List.of("[LP] Set permission pet.type.fox to true for gustaaaaaaaaa in context global."))).isNull();
        assertThat(Replies.errorIn(List.of("\u001B[0;32;1m$10 added.\u001B[m"))).isNull();
        assertThat(Replies.errorIn(List.of())).isNull();
    }

    @Test
    void theCommandEchoIsNotAReply() {
        List<String> lines = List.of("CONSOLE issued server command: /eco give Error 10", "§a$10 added to Error account.");
        assertThat(Replies.errorIn(lines)).isNull();
        assertThat(Replies.join(lines)).isEqualTo("$10 added to Error account.");
    }
}
