package net.conciergetickets.concierge;

import com.fasterxml.jackson.databind.JsonNode;

public final class PermissionException extends ConciergeException {
    public PermissionException(String message, int status, String code, JsonNode body) {
        super(message, status, code, body);
    }
}
