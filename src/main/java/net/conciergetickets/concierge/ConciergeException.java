package net.conciergetickets.concierge;

import com.fasterxml.jackson.databind.JsonNode;

/** Base error for non-2xx responses, network failures (status 0) and tool errors. */
public class ConciergeException extends RuntimeException {
    private final int status;
    private final String code;
    private final transient JsonNode body;

    public ConciergeException(String message, int status, String code, JsonNode body, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.code = code;
        this.body = body;
    }

    public ConciergeException(String message, int status, String code, JsonNode body) {
        this(message, status, code, body, null);
    }

    public int status() { return status; }
    public String code() { return code; }
    public JsonNode body() { return body; }

    static ConciergeException fromResponse(int status, JsonNode body, Double retryAfter) {
        String msg = body != null && body.path("error").isTextual() ? body.get("error").asText() : "HTTP " + status;
        String code = body != null && body.path("code").isTextual() ? body.get("code").asText() : null;
        return switch (status) {
            case 401 -> new AuthenticationException(msg, status, code, body);
            case 403 -> new PermissionException(msg, status, code, body);
            case 404 -> new NotFoundException(msg, status, code, body);
            case 429 -> new RateLimitException(msg, status, code, body, retryAfter);
            default -> new ConciergeException(msg, status, code, body);
        };
    }
}
