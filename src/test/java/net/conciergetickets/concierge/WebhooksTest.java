package net.conciergetickets.concierge;

import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class WebhooksTest {
    private static final String BODY = "{\"event\":\"ticket_created\",\"timestamp\":\"2026-01-01T00:00:00.000Z\",\"data\":{\"ticketId\":\"t1\"}}";
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:10Z");

    private static String sign(String body, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void validSignature() throws Exception {
        Webhooks.Event e = Webhooks.verify(BODY, sign(BODY, "whsec"), "whsec", Webhooks.DEFAULT_TOLERANCE, NOW);
        assertEquals("ticket_created", e.event());
        assertEquals("t1", e.data().path("ticketId").asText());
        assertEquals(Instant.parse("2026-01-01T00:00:00Z"), e.timestamp());
    }

    @Test
    void badSignature() {
        assertThrows(WebhookVerificationException.class, () -> Webhooks.verify(BODY, "0".repeat(64), "whsec", null, NOW));
        assertThrows(WebhookVerificationException.class, () -> Webhooks.verify(BODY, "zz", "whsec", null, NOW));
    }

    @Test
    void tamperedBody() throws Exception {
        String sig = sign(BODY, "whsec");
        assertThrows(WebhookVerificationException.class, () -> Webhooks.verify(BODY.replace("t1", "t2"), sig, "whsec", null, NOW));
    }

    @Test
    void staleTimestamp() throws Exception {
        String sig = sign(BODY, "whsec");
        WebhookVerificationException e = assertThrows(WebhookVerificationException.class,
                () -> Webhooks.verify(BODY, sig, "whsec", Webhooks.DEFAULT_TOLERANCE, NOW.plus(Duration.ofMinutes(6))));
        assertTrue(e.getMessage().contains("tolerance"));
    }

    @Test
    void toleranceCanBeDisabled() throws Exception {
        assertEquals("ticket_created", Webhooks.verify(BODY, sign(BODY, "whsec"), "whsec", null, NOW).event());
    }
}
