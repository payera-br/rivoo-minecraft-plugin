package dev.rivoo.minecraft.core.api;

import dev.rivoo.minecraft.core.J8;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.rivoo.minecraft.core.catalog.Product;

import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Cliente mínimo do protocolo do agente da Rivoo ({@code /v1/agent}). Chamadas bloqueantes: usar fora da main thread. */
public final class RivooClient implements RivooApi, PairingApi {
    /** Tipo da conexão na Rivoo. */
    public static final String TYPE = "MINECRAFT";
    /** Prefixo das chaves de conexão; a chave pareada é {@code rck_<segredo>}. */
    public static final String KEY_PREFIX = "rck_";
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final Gson GSON = new Gson();

    private static final int CONNECT_TIMEOUT_MS = 5000;
    private final String baseUrl;
    private final String apiKey;
    private final String pluginVersion;
    /** A consulta da fila aberta agora, para {@link #interruptPoll()}. */
    private volatile HttpURLConnection openPoll;
    /** A consulta que {@link #interruptPoll()} encerrou: a leitura dela falha com IOException. */
    private volatile HttpURLConnection interrupted;

    public RivooClient(String baseUrl, String apiKey) {
        this(baseUrl, apiKey, null);
    }

    public RivooClient(String baseUrl, String apiKey, String pluginVersion) {
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.apiKey = apiKey;
        this.pluginVersion = pluginVersion;
    }

    /** sha256 em hex minúsculo, como a Rivoo compara os hashes do pareamento. */
    public static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) hex.append(Character.forDigit((b >> 4) & 0xf, 16)).append(Character.forDigit(b & 0xf, 16));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** MOTD sem formatação (§x) nem caracteres de controle, até 100 caracteres (o que a Rivoo guarda). */
    public static String cleanMotd(String motd) {
        if (motd == null) return null;
        String clean = motd.replaceAll("§.", "").replaceAll("[\\x00-\\x1f\\x7f]", "");
        return clean.length() > 100 ? clean.substring(0, 100) : clean;
    }

    // ---- pareamento (público) ----

    @Override
    public PairingTicket startPairing(String secret, String agentVersion, String gameVersion, String motd, int port)
            throws IOException, InterruptedException {
        JsonObject server = new JsonObject();
        if (gameVersion != null) server.addProperty("gameVersion", cut(gameVersion, 32));
        if (motd != null) server.addProperty("motd", cleanMotd(motd));
        if (port > 0 && port <= 65535) server.addProperty("port", port);
        JsonObject body = new JsonObject();
        body.addProperty("type", TYPE);
        body.addProperty("agentVersion", cut(agentVersion == null ? "dev" : agentVersion, 32));
        // O segredo só viaja na consulta de status; aqui vão o hash de busca e o hash da chave futura.
        body.addProperty("lookupHash", sha256Hex("pair:" + secret));
        body.addProperty("keyHash", sha256Hex(KEY_PREFIX + secret));
        body.add("server", server);
        JsonObject data = send(post("/v1/agent/pairings", body).build());
        return new PairingTicket(str(data, "code"), instant(str(data, "expiresAt")),
                data.has("pollSeconds") ? data.get("pollSeconds").getAsInt() : 5);
    }

    @Override
    public PairingStatus pairingStatus(String secret) throws IOException, InterruptedException {
        JsonObject data = send(request("/v1/agent/pairings/current").header("Authorization", "Pairing " + secret)
                .GET().build());
        if (!"claimed".equals(str(data, "status"))) return PairingStatus.PENDING;
        return new PairingStatus(true, str(obj(data, "connection"), "name"), str(obj(data, "project"), "name"));
    }

    // ---- conexão (chave rck_) ----

    @Override
    public ServerInfo connection() throws IOException, InterruptedException {
        JsonObject data = send(authed("/v1/agent/connection").GET().build());
        JsonObject connection = obj(data, "connection");
        return new ServerInfo(str(connection, "id"), str(connection, "name"), str(obj(data, "project"), "name"),
                str(data, "minAgentVersion"));
    }

    @Override
    public void heartbeat(String agentVersion, Map<String, Object> details) throws IOException, InterruptedException {
        JsonObject body = new JsonObject();
        body.addProperty("agentVersion", cut(agentVersion == null ? "dev" : agentVersion, 32));
        if (details != null) body.add("details", GSON.toJsonTree(details));
        send(post("/v1/agent/heartbeat", body).header("Authorization", "Bearer " + apiKey).build());
    }

    @Override
    public List<Product> catalog() throws IOException, InterruptedException {
        return products(send(authed("/v1/agent/catalog").GET().build()));
    }

    /** Produtos da resposta do catálogo, na ordem das categorias. */
    static List<Product> products(JsonObject data) {
        List<Product> products = new ArrayList<>();
        if (!data.has("categories")) return products;
        for (JsonElement c : data.getAsJsonArray("categories")) {
            JsonObject cat = c.getAsJsonObject();
            if (!cat.has("products")) continue;
            for (JsonElement el : cat.getAsJsonArray("products")) {
                JsonObject o = el.getAsJsonObject();
                String sku = str(o, "sku");
                if (sku == null) continue;
                String name = str(o, "name");
                boolean giftable = o.has("giftable") && !o.get("giftable").isJsonNull() && o.get("giftable").getAsBoolean();
                int amount = o.has("iconAmount") && !o.get("iconAmount").isJsonNull() ? o.get("iconAmount").getAsInt() : 1;
                boolean glint = o.has("iconGlint") && !o.get("iconGlint").isJsonNull() && o.get("iconGlint").getAsBoolean();
                products.add(new Product(sku, name == null ? sku : name, cents(obj(o, "price")), J8.list(), str(o, "icon"), giftable,
                        amount, glint));
            }
        }
        return products;
    }

    @Override
    public AgentOrder createOrder(String sku, UUID playerId, String playerName, String giftTo, String idempotencyKey)
            throws IOException, InterruptedException {
        JsonObject data = send(post("/v1/agent/orders", orderBody(sku, playerId, playerName, giftTo))
                .header("Authorization", "Bearer " + apiKey)
                .header("Idempotency-Key", idempotencyKey)
                .build());
        JsonObject order = obj(data, "order");
        JsonObject payment = obj(data, "payment");
        JsonObject next = obj(payment, "nextAction");
        boolean pix = next != null && "pix_qr".equals(str(next, "type")) && str(next, "brCode") != null;
        String expires = pix ? firstNonNull(str(next, "expiresAt"), str(payment, "expiresAt")) : null;
        return new AgentOrder(str(order, "id"), str(order, "status"), cents(obj(order, "total")),
                pix ? str(next, "brCode") : null, str(data, "checkoutUrl"), expires == null ? null : instant(expires));
    }

    @Override
    public String orderStatus(String orderId) throws IOException, InterruptedException {
        JsonObject data = send(authed("/v1/agent/orders/" + encode(orderId))
                .GET().build());
        return str(data, "status");
    }

    @Override
    public CommandPage pollCommands(int waitSeconds, int limit, List<OnlinePlayer> online)
            throws IOException, InterruptedException {
        JsonObject body = new JsonObject();
        body.addProperty("wait", waitSeconds);
        body.addProperty("limit", limit);
        JsonArray players = new JsonArray();
        for (OnlinePlayer p : online) {
            JsonObject o = new JsonObject();
            if (p.uuid() != null) o.addProperty("uuid", p.uuid().toString());
            o.addProperty("name", p.name());
            o.addProperty("freeSlots", Math.max(0, Math.min(36, p.freeSlots())));
            players.add(o);
        }
        body.add("players", players);
        // Long-poll: a requisição pode ficar aberta waitSeconds; o timeout tem que passar disso.
        Req req = post("/v1/agent/commands", body)
                .header("Authorization", "Bearer " + apiKey)
                .timeout(TIMEOUT.plusSeconds(waitSeconds))
                .build();
        JsonObject page;
        try {
            page = send(req, true);
        } catch (IOException e) {
            // Interrompida (alguém entrou): volta vazia e a próxima vai na hora, sem pausa.
            if (req.conn != null && interrupted == req.conn) return new CommandPage(new ArrayList<CommandRun>(), false, new ArrayList<CommandPage.SlotWait>());
            throw e;
        }
        List<CommandRun> runs = new ArrayList<>();
        for (JsonElement el : page.getAsJsonArray("data")) {
            JsonObject o = el.getAsJsonObject();
            JsonObject recipient = obj(o, "recipient");
            runs.add(new CommandRun(str(o, "id"), str(o, "command"), uuid(str(recipient, "uuid")),
                    str(recipient, "name"),
                    !o.has("requireOnline") || o.get("requireOnline").getAsBoolean(),
                    o.has("requiredSlots") && !o.get("requiredSlots").isJsonNull()
                            ? o.get("requiredSlots").getAsInt() : 0,
                    str(o, "product")));
        }
        List<CommandPage.SlotWait> needSlots = new ArrayList<>();
        if (page.has("needSlots") && page.get("needSlots").isJsonArray()) {
            for (JsonElement el : page.getAsJsonArray("needSlots")) {
                JsonObject o = el.getAsJsonObject();
                JsonObject recipient = obj(o, "recipient");
                needSlots.add(new CommandPage.SlotWait(uuid(str(recipient, "uuid")), str(recipient, "name"),
                        o.get("requiredSlots").getAsInt()));
            }
        }
        return new CommandPage(runs, page.has("hasMore") && page.get("hasMore").getAsBoolean(), needSlots);
    }

    @Override
    public List<Pending> pending(UUID uuid, String name) throws IOException, InterruptedException {
        String query = "?uuid=" + encode(uuid.toString())
                + "&name=" + encode(name == null ? "" : name);
        return pendingOf(send(authed("/v1/agent/pending" + query).GET().build()));
    }

    /** Itens esperando da resposta de {@code agent/pending}; entradas sem nome são ignoradas. */
    static List<Pending> pendingOf(JsonObject res) {
        List<Pending> out = new ArrayList<>();
        if (!res.has("data") || !res.get("data").isJsonArray()) return out;
        for (JsonElement el : res.getAsJsonArray("data")) {
            if (!el.isJsonObject()) continue;
            JsonObject o = el.getAsJsonObject();
            String product = str(o, "product");
            if (product == null || J8.isBlank(product)) continue;
            int slots = o.has("requiredSlots") && !o.get("requiredSlots").isJsonNull()
                    ? o.get("requiredSlots").getAsInt() : 0;
            out.add(new Pending(product, slots));
        }
        return out;
    }

    @Override
    public List<String> ackCommands(List<AckResult> results) throws IOException, InterruptedException {
        JsonObject body = new JsonObject();
        JsonArray list = new JsonArray();
        for (AckResult r : results) {
            JsonObject o = new JsonObject();
            o.addProperty("id", r.id());
            o.addProperty("status", r.ok() ? "ok" : "failed");
            if (r.error() != null) o.addProperty("error", r.error());
            if (r.output() != null) o.addProperty("output", r.output());
            list.add(o);
        }
        body.add("results", list);
        JsonObject res = send(post("/v1/agent/commands/ack", body)
                .header("Authorization", "Bearer " + apiKey)
                .build());
        // ignored = já não estava pendente nesta conexão (ack repetido, cancelado): também sai da fila.
        List<String> done = new ArrayList<>();
        for (String key : J8.list("acked", "ignored")) {
            if (res.has(key)) res.getAsJsonArray(key).forEach(e -> done.add(e.getAsString()));
        }
        return done;
    }

    // ---- HTTP ----

    /** Uma requisição (HttpURLConnection: existe em todo Java desde o 8). */
    static final class Req {
        final String url;
        final Map<String, String> headers = new LinkedHashMap<>();
        String method = "GET";
        String body;
        Duration timeout = TIMEOUT;
        volatile HttpURLConnection conn;

        Req(String url) {
            this.url = url;
        }

        Req header(String name, String value) {
            headers.put(name, value);
            return this;
        }

        Req timeout(Duration t) {
            timeout = t;
            return this;
        }

        Req GET() {
            method = "GET";
            return this;
        }

        Req build() {
            return this;
        }
    }

    private Req request(String path) {
        return new Req(baseUrl + path)
                .header("Accept", "application/json")
                .header("User-Agent", "RivooMinecraft/" + (pluginVersion == null ? "dev" : pluginVersion));
    }

    private Req authed(String path) {
        return request(path).header("Authorization", "Bearer " + apiKey);
    }

    private Req post(String path, JsonObject body) {
        Req r = request(path).header("Content-Type", "application/json");
        r.method = "POST";
        r.body = body.toString();
        return r;
    }

    /** Fecha a conexão da consulta aberta (de outra thread): a leitura dela falha e ela volta vazia. */
    @Override
    public void interruptPoll() {
        HttpURLConnection conn = openPoll;
        if (conn == null) return;
        interrupted = conn;
        conn.disconnect();
    }

    private JsonObject send(Req req) throws IOException {
        return send(req, false);
    }

    private JsonObject send(Req req, boolean poll) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) new URL(req.url).openConnection();
        req.conn = conn;
        if (poll) openPoll = conn;
        try {
            conn.setRequestMethod(req.method);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout((int) Math.min(Integer.MAX_VALUE, req.timeout.toMillis()));
            conn.setUseCaches(false);
            conn.setInstanceFollowRedirects(false);
            for (Map.Entry<String, String> h : req.headers.entrySet()) conn.setRequestProperty(h.getKey(), h.getValue());
            if (req.body != null) {
                byte[] bytes = req.body.getBytes(StandardCharsets.UTF_8);
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int status = conn.getResponseCode();
            InputStream in = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String text = in == null ? "" : readAll(in);
            if (status / 100 != 2) {
                throw new ApiException(status, text, parseLongOrZero(conn.getHeaderField("Retry-After")));
            }
            if (status == 204 || text.trim().isEmpty()) return new JsonObject();
            try {
                return new JsonParser().parse(text).getAsJsonObject();
            } catch (RuntimeException e) {
                throw new IOException("Resposta inválida da API (HTTP " + status + ")", e);
            }
        } finally {
            if (poll && openPoll == conn) openPoll = null;
        }
    }

    private static String readAll(InputStream in) throws IOException {
        try (InputStream s = in) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = s.read(chunk)) != -1) buf.write(chunk, 0, n);
            return new String(buf.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String encode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Corpo do pedido: 1 unidade do sku, Pix; {@code giftTo} vai no item (o pacote é de outro jogador). */
    static JsonObject orderBody(String sku, UUID playerId, String playerName, String giftTo) {
        JsonObject item = new JsonObject();
        item.addProperty("sku", sku);
        item.addProperty("quantity", 1);
        if (giftTo != null) item.addProperty("giftTo", cut(giftTo, 32));
        JsonArray items = new JsonArray();
        items.add(item);
        // Com o UUID a Rivoo não consulta a Mojang: vale também em servidor offline-mode.
        JsonObject recipient = new JsonObject();
        recipient.addProperty("name", cut(playerName, 32));
        recipient.addProperty("uuid", playerId.toString());
        JsonObject body = new JsonObject();
        body.add("items", items);
        body.add("recipient", recipient);
        body.addProperty("method", "PIX");
        return body;
    }

    private static JsonObject obj(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonObject() ? o.getAsJsonObject(key) : null;
    }

    private static String str(JsonObject o, String key) {
        return o != null && o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : null;
    }

    /** Money da API: {@code {amount, currency}} em centavos. */
    private static int cents(JsonObject money) {
        return money != null && money.has("amount") ? money.get("amount").getAsInt() : 0;
    }

    private static Instant instant(String iso) {
        return OffsetDateTime.parse(iso).toInstant();
    }

    private static UUID uuid(String raw) {
        if (raw == null) return null;
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String firstNonNull(String a, String b) {
        return a != null ? a : b;
    }

    private static String cut(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    private static long parseLongOrZero(String s) {
        try {
            return s == null ? 0L : Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
