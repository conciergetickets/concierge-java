package net.conciergetickets.concierge;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ClientTest {
    @Test
    void listTicketsBuildsUrlAndHeaders() throws Exception {
        try (FakeServer s = new FakeServer().enqueue(200, "{\"tickets\":[{\"id\":\"t1\"}],\"total\":1}")) {
            JsonNode res = s.client().tickets().list("open", null, "u1", 5, 10);
            assertEquals("t1", res.path("tickets").get(0).path("id").asText());
            assertEquals(1, res.path("total").asInt());
            FakeServer.Req r = s.requests.get(0);
            assertEquals("GET", r.method());
            assertEquals("/api/v1/ext/123/tickets?status=open&userId=u1&limit=5&offset=10", r.uri());
            assertEquals("Bearer conc_test", r.headers().getFirst("Authorization"));
            assertEquals("concierge-java/" + ConciergeClient.VERSION, r.headers().getFirst("User-Agent"));
        }
    }

    @Test
    void csatSummaryShape() throws Exception {
        try (FakeServer s = new FakeServer().enqueue(200, "{\"average\":4.5,\"count\":2,\"distribution\":{\"4\":1,\"5\":1}}")) {
            JsonNode res = s.client().csat().summary();
            assertEquals(4.5, res.path("average").asDouble());
            assertEquals(1, res.path("distribution").path("5").asInt());
            assertEquals("/api/v1/ext/123/csat", s.requests.get(0).uri());
        }
    }

    @Test
    void updateSendsJsonBody() throws Exception {
        try (FakeServer s = new FakeServer().enqueue(200, "{\"id\":\"t1\"}")) {
            s.client().tickets().update("t1", Map.of("priority", "high"));
            assertEquals("PATCH", s.requests.get(0).method());
            assertEquals("{\"priority\":\"high\"}", s.requests.get(0).body());
            assertEquals("application/json", s.requests.get(0).headers().getFirst("Content-Type"));
        }
    }

    @Test
    void booleanQueryCsvExportAndEmptyDelete() throws Exception {
        try (FakeServer s = new FakeServer()
                .enqueue(200, "{\"customers\":[],\"total\":0}")
                .enqueue(200, "a,b\n1,2", Map.of("Content-Type", "text/csv"))
                .enqueue(204, "", Map.of())) {
            ConciergeClient c = s.client();
            c.customers().list(null, true, null);
            assertTrue(s.requests.get(0).uri().endsWith("/customers?vip=true"));
            assertEquals("a,b\n1,2", c.analytics().export(null, "csv").asText());
            assertNull(c.kb().delete("a1"));
        }
    }

    @Test
    void retriesOn429And5xx() throws Exception {
        try (FakeServer s = new FakeServer()
                .enqueue(429, "{\"error\":\"slow\"}", Map.of("Retry-After", "0"))
                .enqueue(503, "", Map.of("Retry-After", "0"))
                .enqueue(200, "[]")) {
            assertTrue(s.client().tags().list().isArray());
            assertEquals(3, s.requests.size());
        }
    }

    @Test
    void rateLimitAfterRetriesExhausted() throws Exception {
        try (FakeServer s = new FakeServer().enqueue(429, "{\"error\":\"slow down\",\"code\":\"rate_limited\"}",
                Map.of("Content-Type", "application/json", "Retry-After", "7"))) {
            RateLimitException e = assertThrows(RateLimitException.class, () -> s.client(0).tags().list());
            assertEquals("slow down", e.getMessage());
            assertEquals("rate_limited", e.code());
            assertEquals(7.0, e.retryAfter());
        }
    }

    @ParameterizedTest
    @CsvSource({"401,AuthenticationException", "403,PermissionException", "404,NotFoundException", "400,ConciergeException"})
    void typedErrors(int status, String cls) throws Exception {
        try (FakeServer s = new FakeServer().enqueue(status, "{\"error\":\"nope\"}")) {
            ConciergeException e = assertThrows(ConciergeException.class, () -> s.client().agents().get("a1"));
            assertEquals(cls, e.getClass().getSimpleName());
            assertEquals("nope", e.getMessage());
            assertEquals(status, e.status());
        }
    }

    @Test
    void defaultBaseUrl() {
        assertEquals("https://api.conciergetickets.net", ConciergeClient.builder().apiKey("k").build().baseUrl());
    }

    @Test
    void accountUsesAccountTokenOnDashboardRoutes() throws Exception {
        try (FakeServer s = new FakeServer().enqueue(200, "{\"id\":\"u1\"}").enqueue(503, "")
                .enqueue(200, "{\"id\":\"k1\",\"token\":\"cpat_x\"}").enqueue(204, "").enqueue(200, "[]")) {
            ConciergeClient c = ConciergeClient.builder().accountToken("cpat_test").maxRetries(1)
                    .baseUrl("http://127.0.0.1:" + s.port()).build();
            assertEquals("u1", c.account().me().path("id").asText());
            assertEquals("/api/v1/auth/me", s.requests.get(0).uri());
            assertEquals("Bearer cpat_test", s.requests.get(0).headers().getFirst("Authorization"));
            assertEquals("cpat_x", c.account().createToken("ci").path("token").asText());
            assertEquals("{\"name\":\"ci\"}", s.requests.get(2).body());
            c.account().revokeToken("k1");
            assertEquals("DELETE", s.requests.get(3).method());
            assertEquals("/api/v1/auth/tokens/k1", s.requests.get(3).uri());
            c.account().request("GET", "/guilds/9/panels", null, Map.of("limit", 2));
            assertEquals("/api/v1/guilds/9/panels?limit=2", s.requests.get(4).uri());
        }
    }

    @Test
    void accountMissingTokenThrows() throws Exception {
        try (FakeServer s = new FakeServer()) {
            IllegalStateException e = assertThrows(IllegalStateException.class, () -> s.client().account().me());
            assertTrue(e.getMessage().contains("CONCIERGE_ACCOUNT_TOKEN"));
        }
    }
}
