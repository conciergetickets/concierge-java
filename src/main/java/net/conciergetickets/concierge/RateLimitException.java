package net.conciergetickets.concierge;

import com.fasterxml.jackson.databind.JsonNode;

public final class RateLimitException extends ConciergeException {
    private final Double retryAfter;

    public RateLimitException(String message, int status, String code, JsonNode body, Double retryAfter) {
        super(message, status, code, body);
        this.retryAfter = retryAfter;
    }

    /** Seconds from the Retry-After header, or null. */
    public Double retryAfter() { return retryAfter; }
}
