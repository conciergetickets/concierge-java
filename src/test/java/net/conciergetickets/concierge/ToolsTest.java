package net.conciergetickets.concierge;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ToolsTest {
    private static final ObjectMapper M = new ObjectMapper();

    private static FakeServer handshake(FakeServer s) {
        return s.enqueue(200, "{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{}}", Map.of("Content-Type", "application/json", "mcp-session-id", "sess-1"))
                .enqueue(202, "", Map.of());
    }

    private static JsonNode json(String s) throws Exception { return M.readTree(s); }

    @Test
    void handshakeAndTypedCallOverSse() throws Exception {
        try (FakeServer s = handshake(new FakeServer()).enqueue(200,
                "event: message\ndata: {\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"{\\\"ok\\\":true}\"}]}}\n\n",
                Map.of("Content-Type", "text/event-stream"))) {
            JsonNode res = s.client().tools().addTag("ticket-1", "vip");
            assertTrue(res.path("ok").asBoolean());
            assertEquals("/api/v1/guilds/123/mcp", s.requests.get(0).uri());
            assertEquals("initialize", json(s.requests.get(0).body()).path("method").asText());
            assertEquals("notifications/initialized", json(s.requests.get(1).body()).path("method").asText());
            JsonNode call = json(s.requests.get(2).body());
            assertEquals("tools/call", call.path("method").asText());
            assertEquals(json("{\"name\":\"add_tag\",\"arguments\":{\"ticketId\":\"ticket-1\",\"tag\":\"vip\"}}"), call.path("params"));
            assertEquals("sess-1", s.requests.get(2).headers().getFirst("mcp-session-id"));
            assertEquals("Bearer mcp_test", s.requests.get(2).headers().getFirst("Authorization"));
        }
    }

    @Test
    void nullOptionalsOmittedAndTextReturned() throws Exception {
        try (FakeServer s = handshake(new FakeServer()).enqueue(200, "{\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"done\"}]}}")) {
            assertEquals("done", s.client().tools().addToBlacklist("u1", null, null).asText());
            assertEquals(json("{\"userId\":\"u1\"}"), json(s.requests.get(2).body()).path("params").path("arguments"));
        }
    }

    @Test
    void reinitializesOnExpiredSession() throws Exception {
        FakeServer s = handshake(new FakeServer()).enqueue(404, "{\"error\":\"Session not found\"}");
        handshake(s).enqueue(200, "{\"jsonrpc\":\"2.0\",\"id\":5,\"result\":{\"content\":[{\"type\":\"text\",\"text\":\"[]\"}]}}");
        try (s) {
            assertTrue(s.client().tools().call("list_tags").isArray());
            assertEquals(6, s.requests.size());
        }
    }

    @Test
    void toolErrorThrows() throws Exception {
        try (FakeServer s = handshake(new FakeServer()).enqueue(200,
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"isError\":true,\"content\":[{\"type\":\"text\",\"text\":\"Ticket not found\"}]}}")) {
            ConciergeException e = assertThrows(ConciergeException.class, () -> s.client().tools().call("get_ticket", Map.of("ticketId", "x")));
            assertEquals("Ticket not found", e.getMessage());
            assertEquals("tool_error", e.code());
        }
    }
}
