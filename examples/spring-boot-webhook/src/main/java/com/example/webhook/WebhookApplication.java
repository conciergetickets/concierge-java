package com.example.webhook;

import net.conciergetickets.concierge.WebhookVerificationException;
import net.conciergetickets.concierge.Webhooks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

// mvn spring-boot:run with CONCIERGE_WEBHOOK_SECRET set.
@SpringBootApplication
@RestController
public class WebhookApplication {
    private static final Logger log = LoggerFactory.getLogger(WebhookApplication.class);

    @Value("${CONCIERGE_WEBHOOK_SECRET}")
    private String secret;

    public static void main(String[] args) {
        SpringApplication.run(WebhookApplication.class, args);
    }

    // Take the body as a String so the signature is checked against the raw bytes.
    @PostMapping("/webhooks/concierge")
    public ResponseEntity<?> receive(@RequestBody String payload,
                                     @RequestHeader(value = "X-Concierge-Signature", required = false) String signature) {
        Webhooks.Event event;
        try {
            event = Webhooks.verify(payload, signature, secret);
        } catch (WebhookVerificationException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
        switch (event.event()) {
            case "ticket_created" -> log.info("New ticket {}", event.data());
            case "csat_received" -> log.info("CSAT {}", event.data());
            default -> { }
        }
        return ResponseEntity.noContent().build();
    }
}
