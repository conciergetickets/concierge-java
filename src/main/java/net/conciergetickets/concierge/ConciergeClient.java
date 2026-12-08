package net.conciergetickets.concierge;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Concierge API client. Thread-safe; build one and reuse it.
 *
 * <p>Unset options fall back to CONCIERGE_API_KEY, CONCIERGE_MCP_KEY, CONCIERGE_GUILD_ID, CONCIERGE_BASE_URL,
 * CONCIERGE_ACCOUNT_TOKEN.
 */
public final class ConciergeClient {
    public static final String VERSION = "0.2.0";
    static final ObjectMapper MAPPER = new ObjectMapper();

    private final String apiKey;
    private final String mcpKey;
    private final String guildId;
    private final String accountToken;
    private final String baseUrl;
    private final Duration timeout;
    private final int maxRetries;
    private final HttpClient http;

    private final Resources.Tickets tickets = new Resources.Tickets(this);
    private final Resources.Agents agents = new Resources.Agents(this);
    private final Resources.Customers customers = new Resources.Customers(this);
    private final Resources.Tags tags = new Resources.Tags(this);
    private final Resources.Kb kb = new Resources.Kb(this);
    private final Resources.Transcripts transcripts = new Resources.Transcripts(this);
    private final Resources.Analytics analytics = new Resources.Analytics(this);
    private final Resources.Csat csat = new Resources.Csat(this);
    private final Tools tools = new Tools(this);
    private final Resources.Account account = new Resources.Account(this);

    private ConciergeClient(Builder b) {
        this.apiKey = b.apiKey != null ? b.apiKey : env("CONCIERGE_API_KEY");
        this.mcpKey = b.mcpKey != null ? b.mcpKey : env("CONCIERGE_MCP_KEY");
        this.guildId = b.guildId != null ? b.guildId : env("CONCIERGE_GUILD_ID");
        this.accountToken = b.accountToken != null ? b.accountToken : env("CONCIERGE_ACCOUNT_TOKEN");
        String base = b.baseUrl != null ? b.baseUrl : env("CONCIERGE_BASE_URL");
        this.baseUrl = (base != null ? base : "https://api.conciergetickets.net").replaceAll("/+$", "");
        this.timeout = b.timeout;
        this.maxRetries = b.maxRetries;
        this.http = b.httpClient != null ? b.httpClient : HttpClient.newBuilder().connectTimeout(b.timeout).build();
    }

    public static Builder builder() { return new Builder(); }

    /** Client configured entirely from environment variables. */
    public static ConciergeClient fromEnv() { return builder().build(); }

    public Resources.Tickets tickets() { return tickets; }
    public Resources.Agents agents() { return agents; }
    public Resources.Customers customers() { return customers; }
    public Resources.Tags tags() { return tags; }
    public Resources.Kb kb() { return kb; }
    public Resources.Transcripts transcripts() { return transcripts; }
    public Resources.Analytics analytics() { return analytics; }
    public Resources.Csat csat() { return csat; }
    public Tools tools() { return tools; }
    /** Dashboard routes, authenticated with the account token (cpat_). */
    public Resources.Account account() { return account; }

    public String baseUrl() { return baseUrl; }
    public String apiKey() { return apiKey; }
    public String mcpKey() { return mcpKey; }
    public String guildId() { return guildId; }

    /**
     * Call a REST endpoint under /api/v1/ext/{guildId}. Null query values are dropped.
     *
     * @return the JSON body, a TextNode for non-JSON bodies (e.g. CSV), or null for an empty body
     */
    public JsonNode request(String method, String path, Map<String, ?> query, Object body) {
        if (apiKey == null) throw new IllegalStateException("Missing API key: set apiKey or CONCIERGE_API_KEY");
        return call(method, "/api/v1/ext/" + enc(requireGuild()) + path, apiKey, query, body);
    }

    /** Call a dashboard route under /api/v1 with the account token. Use {@link #account()}. */
    JsonNode accountRequest(String method, String path, Map<String, ?> query, Object body) {
        if (accountToken == null) throw new IllegalStateException("Missing account token: set accountToken or CONCIERGE_ACCOUNT_TOKEN");
        return call(method, "/api/v1/" + path.replaceFirst("^/+", ""), accountToken, query, body);
    }

    private JsonNode call(String method, String path, String key, Map<String, ?> query, Object body) {
        StringBuilder url = new StringBuilder(baseUrl).append(path);
        char sep = '?';
        if (query != null) {
            for (Map.Entry<String, ?> e : query.entrySet()) {
                if (e.getValue() == null) continue;
                url.append(sep).append(enc(e.getKey())).append('=').append(enc(String.valueOf(e.getValue())));
                sep = '&';
            }
        }
        String json = body == null ? null : toJson(body);
        HttpResponse<String> res = send(() -> {
            HttpRequest.Builder r = HttpRequest.newBuilder(URI.create(url.toString()))
                    .header("Authorization", "Bearer " + key)
                    .header("Accept", "application/json");
            if (json != null) {
                r.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(json));
            } else {
                r.method(method, HttpRequest.BodyPublishers.noBody());
            }
            return r;
        });
        return decode(res.body());
    }

    /** Sends with retries on network errors, 429 and 5xx; throws typed errors for other non-2xx. */
    HttpResponse<String> send(java.util.function.Supplier<HttpRequest.Builder> build) {
        for (int attempt = 0; ; attempt++) {
            HttpRequest req = build.get().timeout(timeout).header("User-Agent", "concierge-java/" + VERSION).build();
            HttpResponse<String> res;
            try {
                res = http.send(req, HttpResponse.BodyHandlers.ofString());
            } catch (IOException e) {
                if (attempt >= maxRetries) throw new ConciergeException("Concierge request failed: " + e.getMessage(), 0, null, null, e);
                sleep(attempt, null);
                continue;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ConciergeException("Interrupted", 0, null, null, e);
            }
            int status = res.statusCode();
            if (status < 300) return res;
            // shortcut: only the delta-seconds form of Retry-After is parsed, HTTP-date falls back to backoff
            Double retryAfter = res.headers().firstValue("retry-after").map(v -> {
                try { return Double.parseDouble(v.trim()); } catch (NumberFormatException e) { return null; }
            }).orElse(null);
            if ((status == 429 || status >= 500) && attempt < maxRetries) {
                sleep(attempt, retryAfter);
                continue;
            }
            throw ConciergeException.fromResponse(status, decode(res.body()), retryAfter);
        }
    }

    String requireGuild() {
        if (guildId == null) throw new IllegalStateException("Missing guild ID: set guildId or CONCIERGE_GUILD_ID");
        return guildId;
    }

    static JsonNode decode(String text) {
        if (text == null || text.isEmpty()) return null;
        try {
            return MAPPER.readTree(text);
        } catch (JsonProcessingException e) {
            return TextNode.valueOf(text);
        }
    }

    static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Cannot serialize request body", e);
        }
    }

    static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20"); }

    private static void sleep(int attempt, Double retryAfter) {
        double seconds = retryAfter != null
                ? Math.max(0, Math.min(retryAfter, 60))
                : Math.min(8, 0.5 * Math.pow(2, attempt)) * (0.5 + ThreadLocalRandom.current().nextDouble() / 2);
        try {
            Thread.sleep((long) (seconds * 1000));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConciergeException("Interrupted", 0, null, null, e);
        }
    }

    private static String env(String name) {
        String v = System.getenv(name);
        return v == null || v.isEmpty() ? null : v;
    }

    public static final class Builder {
        private String apiKey, mcpKey, guildId, baseUrl, accountToken;
        private Duration timeout = Duration.ofSeconds(30);
        private int maxRetries = 2;
        private HttpClient httpClient;

        public Builder apiKey(String v) { apiKey = v; return this; }
        public Builder mcpKey(String v) { mcpKey = v; return this; }
        public Builder guildId(String v) { guildId = v; return this; }
        /** Account token (cpat_), used only for {@link ConciergeClient#account()}. */
        public Builder accountToken(String v) { accountToken = v; return this; }
        public Builder baseUrl(String v) { baseUrl = v; return this; }
        public Builder timeout(Duration v) { timeout = v; return this; }
        public Builder maxRetries(int v) { maxRetries = v; return this; }
        /** Use your own java.net.http.HttpClient (proxy, executor, SSL). */
        public Builder httpClient(HttpClient v) { httpClient = v; return this; }
        public ConciergeClient build() { return new ConciergeClient(this); }
    }
}
