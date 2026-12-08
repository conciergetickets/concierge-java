package net.conciergetickets.concierge;

import com.fasterxml.jackson.databind.JsonNode;

public final class NotFoundException extends ConciergeException {
    public NotFoundException(String message, int status, String code, JsonNode body) {
        super(message, status, code, body);
    }
}
