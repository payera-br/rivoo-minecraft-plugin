package dev.rivoo.minecraft.core.delivery;

import dev.rivoo.minecraft.core.J8;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.rivoo.minecraft.core.api.AckResult;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;

/**
 * Comandos já executados cujo ack ainda não foi confirmado pela Rivoo, em disco
 * ({@code plugins/Rivoo/acks.json}). Se o servidor reiniciar antes do ack, o comando não roda de novo:
 * volta da fila e só recebe o ack com o resultado guardado.
 */
public final class AckStore {
    private final Path file;
    private final Logger log;
    private final Saver saver;
    /** False after a failed save until a later save succeeds. */
    private boolean healthy = true;
    private final Map<String, AckResult> pending = new LinkedHashMap<>();

    /** Writes the whole file durably; swappable so tests can simulate a disk that rejects writes. */
    @FunctionalInterface
    public interface Saver {
        void save(Path file, byte[] data) throws IOException;
    }

    public AckStore(Path file, Logger log) {
        this(file, log, AckStore::saveDurably);
    }

    public AckStore(Path file, Logger log, Saver saver) {
        this.file = file;
        this.log = log;
        this.saver = saver;
        load();
    }

    public synchronized Optional<AckResult> get(String runId) {
        return Optional.ofNullable(pending.get(runId));
    }

    public synchronized List<AckResult> all() {
        return new ArrayList<>(pending.values());
    }

    /**
     * Grava antes do ack. Devolve false se a gravação falhar: o resultado fica só na memória (avisado no
     * log) e quem chama deve parar de executar comandos, senão um restart os executaria de novo.
     */
    public synchronized boolean put(AckResult result) {
        pending.put(result.id(), result);
        return save();
    }

    /** False after a failed save, until a later save works: callers must not run commands meanwhile. */
    public synchronized boolean healthy() {
        return healthy;
    }

    /** Retries saving the current state; true (and healthy again) if it worked. */
    public synchronized boolean retrySave() {
        return save();
    }

    public synchronized void forget(Collection<String> runIds) {
        if (runIds.isEmpty()) return;
        boolean changed = false;
        for (String id : runIds) changed |= pending.remove(id) != null;
        if (changed) save();
    }

    private void load() {
        if (!Files.exists(file)) return;
        try {
            JsonArray list = new JsonParser().parse(J8.readString(file)).getAsJsonArray();
            for (JsonElement el : list) {
                JsonObject o = el.getAsJsonObject();
                String id = o.get("id").getAsString();
                boolean ok = o.get("ok").getAsBoolean();
                String error = o.has("error") && !o.get("error").isJsonNull() ? o.get("error").getAsString() : null;
                String output = o.has("output") && !o.get("output").isJsonNull() ? o.get("output").getAsString() : null;
                pending.put(id, ok ? AckResult.ok(id, output) : AckResult.failed(id, error, output));
            }
        } catch (IOException | RuntimeException e) {
            log.warning("Não foi possível ler " + file.getFileName() + " (" + e.getMessage() + "); seguindo sem ele.");
        }
    }

    private boolean save() {
        JsonArray list = new JsonArray();
        for (AckResult r : pending.values()) {
            JsonObject o = new JsonObject();
            o.addProperty("id", r.id());
            o.addProperty("ok", r.ok());
            if (r.error() != null) o.addProperty("error", r.error());
            if (r.output() != null) o.addProperty("output", r.output());
            list.add(o);
        }
        try {
            saver.save(file, list.toString().getBytes(StandardCharsets.UTF_8));
            if (!healthy) log.info(file.getFileName() + " voltou a ser gravado.");
            healthy = true;
            return true;
        } catch (IOException | RuntimeException e) {
            // Logged once per outage (the engine reports one severe per batch), so acks do not spam the log.
            if (healthy) log.warning("Falha ao salvar " + file.getFileName() + ": " + e.getMessage());
            healthy = false;
            return false;
        }
    }

    /** Writes a .tmp, forces it to disk, then moves it over the real file atomically. */
    private static void saveDurably(Path file, byte[] data) throws IOException {
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            try (FileChannel ch = FileChannel.open(tmp, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING)) {
                ByteBuffer buf = ByteBuffer.wrap(data);
                while (buf.hasRemaining()) ch.write(buf);
                ch.force(true);
            }
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            try { Files.deleteIfExists(tmp); } catch (IOException ignored) { }
            throw e;
        }
    }
}
