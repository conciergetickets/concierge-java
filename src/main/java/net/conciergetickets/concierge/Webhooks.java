package net.conciergetickets.concierge;

import com.fasterxml.jackson.databind.JsonNode;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;

/** Verifies webhooks sent by Concierge. */
public final class Webhooks {
    public static final Duration DEFAULT_TOLERANCE = Duration.ofMinutes(5);

    /** A verified webhook delivery. */
    public record Event(String event, Instant timestamp, JsonNode data) {}

    private Webhooks() {}

    /** Verify with the default 5-minute timestamp tolerance. */
    public static Event verify(String payload, String signature, String secret) {
        return verify(payload, signature, secret, DEFAULT_TOLERANCE, Instant.now());
    }

    /**
     * @param payload   the RAW request body, exactly as received
     * @param signature the X-Concierge-Signature header
     * @param tolerance max age of body.timestamp; null skips the replay check
     * @throws WebhookVerificationException if the signature, body or timestamp is bad
     */
    public static Event verify(String payload, String signature, String secret, Duration tolerance, Instant now) {
        if (signature == null || signature.isBlank()) throw new WebhookVerificationException("Missing X-Concierge-Signature header");
        byte[] expected;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            expected = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
        byte[] given;
        try {
            given = HexFormat.of().parseHex(signature.trim().toLowerCase());
        } catch (IllegalArgumentException e) {
            throw new WebhookVerificationException("Signature mismatch");
        }
        if (!MessageDigest.isEqual(expected, given)) throw new WebhookVerificationException("Signature mismatch");

        JsonNode root = ConciergeClient.decode(payload);
        if (root == null || !root.isObject()) throw new WebhookVerificationException("Body is not a JSON object");

        Instant ts = null;
        try {
            if (root.path("timestamp").isTextual()) ts = OffsetDateTime.parse(root.get("timestamp").asText()).toInstant();
        } catch (DateTimeParseException ignored) {
            // handled below
        }
        if (tolerance != null && (ts == null || Duration.between(ts, now).abs().compareTo(tolerance) > 0)) {
            throw new WebhookVerificationException("Timestamp outside tolerance");
        }
        return new Event(root.path("event").asText(), ts, root.path("data"));
    }
}
