package net.conciergetickets.concierge;

import com.fasterxml.jackson.databind.JsonNode;

public final class AuthenticationException extends ConciergeException {
    public AuthenticationException(String message, int status, String code, JsonNode body) {
        super(message, status, code, body);
    }
}
