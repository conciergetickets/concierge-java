package net.conciergetickets.concierge;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** Tools API (MCP Streamable HTTP, JSON-RPC 2.0). Typed methods are generated into GeneratedTools. */
public final class Tools extends GeneratedTools {
    private final ConciergeClient client;
    private final AtomicInteger nextId = new AtomicInteger();
    private volatile String sessionId;
    private volatile boolean initialized;

    Tools(ConciergeClient client) { this.client = client; }

    /**
     * Call a tool by name. Null argument values are dropped.
     *
     * @return the tool's JSON output, a TextNode for plain-text output, or the raw result when there is no text
     * @throws ConciergeException with code "tool_error" when the tool reports isError
     */
    @Override
    public JsonNode call(String name, Map<String, ?> arguments) {
        Map<String, Object> args = new LinkedHashMap<>();
        if (arguments != null) arguments.forEach((k, v) -> { if (v != null) args.put(k, v); });

        JsonNode result = rpc("tools/call", Map.of("name", name, "arguments", args), false);
        StringBuilder text = new StringBuilder();
        for (JsonNode c : result.path("content")) {
            if ("text".equals(c.path("type").asText())) text.append(c.path("text").asText());
        }
        JsonNode value = text.length() == 0 ? result : ConciergeClient.decode(text.toString());
        if (result.path("isError").asBoolean(false)) {
            throw new ConciergeException(value.isTextual() ? value.asText() : "Tool " + name + " failed", 0, "tool_error", value);
        }
        return value;
    }

    public JsonNode call(String name) { return call(name, null); }

    /** The tool catalogue (name, description, inputSchema). */
    public JsonNode list() { return rpc("tools/list", Map.of(), false).path("tools"); }

    private JsonNode rpc(String method, Object params, boolean retried) {
        ensureInitialized();
        JsonNode msg;
        try {
            msg = post(Map.of("jsonrpc", "2.0", "id", nextId.incrementAndGet(), "method", method, "params", params), false);
        } catch (ConciergeException e) {
            String detail = (e.getMessage() + e.body()).toLowerCase();
            if (!retried && (e.status() == 400 || e.status() == 404) && detail.contains("session")) {
                synchronized (this) { initialized = false; sessionId = null; } // session expired; re-initialize once
                return rpc(method, params, true);
            }
            throw e;
        }
        if (msg == null || !msg.isObject()) throw new ConciergeException("Empty MCP response", 0, null, msg);
        if (msg.has("error")) {
            JsonNode err = msg.get("error");
            throw new ConciergeException(err.path("message").asText("JSON-RPC error"), 0, err.path("code").asText(null), err);
        }
        return msg.path("result");
    }

    private synchronized void ensureInitialized() {
        if (initialized) return;
        post(Map.of("jsonrpc", "2.0", "id", nextId.incrementAndGet(), "method", "initialize", "params", Map.of(
                "protocolVersion", "2024-11-05",
                "capabilities", Map.of(),
                "clientInfo", Map.of("name", "concierge-java", "version", ConciergeClient.VERSION))), true);
        post(Map.of("jsonrpc", "2.0", "method", "notifications/initialized"), false);
        initialized = true;
    }

    private JsonNode post(Object message, boolean captureSession) {
        String key = client.mcpKey();
        if (key == null) throw new IllegalStateException("Missing MCP key: set mcpKey or CONCIERGE_MCP_KEY");
        URI uri = URI.create(client.baseUrl() + "/api/v1/guilds/" + ConciergeClient.enc(client.requireGuild()) + "/mcp");
        String json = ConciergeClient.toJson(message);
        String session = sessionId;
        HttpResponse<String> res = client.send(() -> {
            HttpRequest.Builder r = HttpRequest.newBuilder(uri)
                    .header("Authorization", "Bearer " + key)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(json));
            if (session != null) r.header("mcp-session-id", session);
            return r;
        });
        if (captureSession) res.headers().firstValue("mcp-session-id").ifPresent(s -> sessionId = s);
        if (res.headers().firstValue("content-type").orElse("").contains("text/event-stream")) {
            JsonNode last = null;
            for (String line : res.body().split("\r?\n")) {
                if (line.startsWith("data:")) {
                    JsonNode n = ConciergeClient.decode(line.substring(5).trim());
                    if (n != null && !(n instanceof TextNode)) last = n;
                }
            }
            return last;
        }
        return ConciergeClient.decode(res.body());
    }
}
