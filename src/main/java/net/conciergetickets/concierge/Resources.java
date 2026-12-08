package net.conciergetickets.concierge;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;

/** REST resources. Results are Jackson JsonNodes; map them with {@code MAPPER.treeToValue(node, MyType.class)}. */
public final class Resources {
    private Resources() {}

    private static Map<String, Object> q(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    private static String seg(String id) { return "/" + ConciergeClient.enc(id); }

    public static final class Tickets {
        private final ConciergeClient c;
        Tickets(ConciergeClient c) { this.c = c; }

        /** @return {@code {"tickets": [Ticket...], "total": int}} */
        public JsonNode list() { return list(null, null, null, null, null); }

        /** Any argument may be null. @return {@code {"tickets": [Ticket...], "total": int}} */
        public JsonNode list(String status, String agentId, String userId, Integer limit, Integer offset) {
            return c.request("GET", "/tickets", q("status", status, "agentId", agentId, "userId", userId, "limit", limit, "offset", offset), null);
        }

        public JsonNode search(String query) { return search(query, null); }
        public JsonNode search(String query, Integer limit) { return c.request("GET", "/tickets/search", q("q", query, "limit", limit), null); }

        public JsonNode get(String ticketId) { return c.request("GET", "/tickets" + seg(ticketId), null, null); }

        /** @param fields any TicketUpdate fields, e.g. {@code Map.of("priority", "high")} */
        public JsonNode update(String ticketId, Object fields) { return c.request("PATCH", "/tickets" + seg(ticketId), null, fields); }
    }

    public static final class Agents {
        private final ConciergeClient c;
        Agents(ConciergeClient c) { this.c = c; }

        public JsonNode list() { return c.request("GET", "/agents", null, null); }
        public JsonNode get(String agentId) { return c.request("GET", "/agents" + seg(agentId), null, null); }
    }

    public static final class Customers {
        private final ConciergeClient c;
        Customers(ConciergeClient c) { this.c = c; }

        public JsonNode list() { return list(null, null, null); }
        public JsonNode list(String query, Boolean vip, Integer limit) { return c.request("GET", "/customers", q("q", query, "vip", vip, "limit", limit), null); }
        /** Look up a customer by Discord user ID. */
        public JsonNode get(String userId) { return c.request("GET", "/customers" + seg(userId), null, null); }
    }

    public static final class Tags {
        private final ConciergeClient c;
        Tags(ConciergeClient c) { this.c = c; }

        public JsonNode list() { return c.request("GET", "/tags", null, null); }
    }

    public static final class Kb {
        private final ConciergeClient c;
        Kb(ConciergeClient c) { this.c = c; }

        public JsonNode list() { return c.request("GET", "/kb", null, null); }
        /** @param article title and content required; optional slug, tags, status, sourceUrl */
        public JsonNode create(Object article) { return c.request("POST", "/kb", null, article); }
        public JsonNode update(String id, Object fields) { return c.request("PATCH", "/kb" + seg(id), null, fields); }
        public JsonNode delete(String id) { return c.request("DELETE", "/kb" + seg(id), null, null); }
    }

    public static final class Transcripts {
        private final ConciergeClient c;
        Transcripts(ConciergeClient c) { this.c = c; }

        public JsonNode list() { return list(null); }
        public JsonNode list(Integer limit) { return c.request("GET", "/transcripts", q("limit", limit), null); }
        public JsonNode get(String ticketId) { return c.request("GET", "/transcripts" + seg(ticketId), null, null); }
    }

    public static final class Analytics {
        private final ConciergeClient c;
        Analytics(ConciergeClient c) { this.c = c; }

        public JsonNode summary(Integer days) { return c.request("GET", "/analytics", q("days", days), null); }
        public JsonNode peakHours(Integer days) { return c.request("GET", "/analytics/peak-hours", q("days", days), null); }
        /** For format "csv" the result is a TextNode; read it with {@code asText()}. */
        public JsonNode export(Integer days, String format) { return c.request("GET", "/analytics/export", q("days", days, "format", format), null); }
    }

    public static final class Csat {
        private final ConciergeClient c;
        Csat(ConciergeClient c) { this.c = c; }

        /** @return {@code {"average": number, "count": int, "distribution": {"<rating>": int}}} */
        public JsonNode summary() { return c.request("GET", "/csat", null, null); }
        public JsonNode responses(Integer limit, Integer minRating) { return c.request("GET", "/csat/responses", q("limit", limit, "minRating", minRating), null); }
    }

    /** Dashboard routes authenticated with an account token (cpat_), acting as its owner across all their servers. */
    public static final class Account {
        private final ConciergeClient c;
        Account(ConciergeClient c) { this.c = c; }

        public JsonNode me() { return request("GET", "/auth/me", null, null); }
        /** May fail with 502 if the owner's Discord session expired. */
        public JsonNode guilds() { return request("GET", "/auth/guilds", null, null); }
        public JsonNode listTokens() { return request("GET", "/auth/tokens", null, null); }
        /** @return {@code {id, name, token, prefix, createdAt}}; the token is shown only once */
        public JsonNode createToken(String name) { return request("POST", "/auth/tokens", Map.of("name", name), null); }
        public void revokeToken(String id) { request("DELETE", "/auth/tokens" + seg(id), null, null); }

        /** Any dashboard route; {@code path} is relative to /api/v1, e.g. {@code "/guilds/123/panels"}. body and query may be null. */
        public JsonNode request(String method, String path, Object body, Map<String, ?> query) {
            return c.accountRequest(method, path, query, body);
        }
    }
}
