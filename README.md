# concierge-java

Java SDK for [Concierge](https://conciergetickets.net), the Discord-native support desk: the REST API, the Tools API (208 operations over MCP) and webhook verification. Java 17+, `java.net.http` and Jackson only.

## Install

```xml
<dependency>
  <groupId>net.conciergetickets</groupId>
  <artifactId>concierge-java</artifactId>
  <version>0.2.0</version>
</dependency>
```

## Auth

| What | Key | Where to get it | Env var |
| --- | --- | --- | --- |
| REST API | `conc_...` API key | Dashboard → Settings → API Keys | `CONCIERGE_API_KEY` |
| Tools API | MCP key | Dashboard → panel → MCP / AI agents | `CONCIERGE_MCP_KEY` |
| Both | Discord server ID | | `CONCIERGE_GUILD_ID` |

Keys are scoped to one server. Builder values win over env vars.

## Quickstart

```java
ConciergeClient concierge = ConciergeClient.builder()
        .apiKey("conc_...")
        .guildId("123456789012345678")
        .build();                     // or ConciergeClient.fromEnv()

JsonNode page = concierge.tickets().list("open", null, null, 20, null); // {"tickets": [...], "total": n}
for (JsonNode t : page.path("tickets")) System.out.println(t.path("id").asText());
```

Results are Jackson `JsonNode`s; map them to your own classes with `ObjectMapper.treeToValue`.

## REST

Optional arguments are nullable.

```java
concierge.tickets().list(status, agentId, userId, limit, offset);   // {"tickets": [...], "total": n}
concierge.tickets().search("refund");
concierge.tickets().get(ticketId);
concierge.tickets().update(ticketId, Map.of("priority", "high", "tags", List.of("billing")));

concierge.agents().list();                 concierge.agents().get(agentId);
concierge.customers().list(null, true, 50); concierge.customers().get(discordUserId);
concierge.tags().list();

JsonNode article = concierge.kb().create(Map.of("title", "Refunds", "content", "..."));
concierge.kb().update(article.path("id").asText(), Map.of("content", "..."));
concierge.kb().delete(article.path("id").asText());

concierge.transcripts().list(10);          concierge.transcripts().get(ticketId);
concierge.analytics().summary(30);         concierge.analytics().peakHours(null);
String csv = concierge.analytics().export(30, "csv").asText();
concierge.csat().summary();                // {"average", "count", "distribution"}
concierge.csat().responses(20, 4);
```

Anything else: `concierge.request("GET", "/tickets", Map.of("limit", 5), null)`.

## Account token (full account access)

An account token (`cpat_...`, created in the dashboard or via `createToken`) acts as you on every dashboard route (`/api/v1/auth/*`, `/api/v1/guilds/{guildId}/*`) across all servers you manage. It is only sent on these routes; it is not accepted on the `/ext/` REST API. Falls back to `CONCIERGE_ACCOUNT_TOKEN`. Treat it like a password.

```java
ConciergeClient client = ConciergeClient.builder().accountToken("cpat_...").build();

JsonNode me = client.account().me();
JsonNode guilds = client.account().guilds(); // 502 if your Discord session expired
JsonNode created = client.account().createToken("ci"); // "token" is shown once
client.account().listTokens();
client.account().revokeToken(created.path("id").asText());

// Any dashboard route, path relative to /api/v1
JsonNode panels = client.account().request("GET", "/guilds/123/panels", null, null);
client.account().request("PATCH", "/guilds/123/panels/p1", Map.of("name", "Support"), null);
```

## Tools API

Every tool in `tools/tools.json` has typed methods in `GeneratedTools.java`: one taking only the required parameters and, when the tool has optional ones, an overload taking all of them (pass `null` to omit).

```java
ConciergeClient concierge = ConciergeClient.builder().mcpKey("...").guildId("...").build();

concierge.tools().addTag("ticket-uuid", "vip");
concierge.tools().addToBlacklist("discord-user-id", "spam", null);

// Any tool by name
concierge.tools().call("list_tags");
concierge.tools().list(); // catalogue with JSON Schemas
```

The client does the MCP handshake, keeps the session ID, re-initializes once if the session expires, and parses JSON tool output (plain text comes back as a `TextNode`). A tool result with `isError` throws `ConciergeException` with `code() == "tool_error"`.

Regenerate after updating `tools/tools.json`: `python3 tools/generate_tools.py`.

## Webhooks

```java
@PostMapping("/webhooks/concierge")
public ResponseEntity<?> receive(@RequestBody String payload,               // raw body
                                 @RequestHeader("X-Concierge-Signature") String signature) {
    try {
        Webhooks.Event event = Webhooks.verify(payload, signature, secret);
        // event.event(), event.timestamp(), event.data()
        return ResponseEntity.noContent().build();
    } catch (WebhookVerificationException e) {
        return ResponseEntity.badRequest().build();
    }
}
```

`verify` checks the HMAC-SHA256 in constant time and rejects events whose `timestamp` is more than 5 minutes off. Use `verify(payload, signature, secret, Duration.ofMinutes(10), Instant.now())` to change that, or a `null` tolerance to skip. Full Spring Boot app: [`examples/spring-boot-webhook`](examples/spring-boot-webhook).

Events: `ticket_created`, `ticket_closed`, `ticket_assigned`, `ticket_escalated`, `ticket_message`, `csat_received`, `agent_status_changed`, `test`.

## Errors

All are unchecked and extend `ConciergeException` (`status()`, `code()`, `body()`):

| Status | Exception |
| --- | --- |
| 401 | `AuthenticationException` |
| 403 | `PermissionException` (e.g. key for another server) |
| 404 | `NotFoundException` |
| 429 | `RateLimitException` (`retryAfter()` seconds) |
| other | `ConciergeException` (status 0 = network failure or tool error) |

## Retries and config

Network errors, 429 and 5xx are retried with exponential backoff and jitter, honouring `Retry-After` (seconds form).

```java
ConciergeClient.builder()
        .baseUrl("https://api.conciergetickets.net") // or CONCIERGE_BASE_URL
        .timeout(Duration.ofSeconds(30))
        .maxRetries(2)
        .httpClient(myHttpClient)                     // optional java.net.http.HttpClient
        .build();
```

`ConciergeClient` is thread-safe; share one instance.

## Development

```bash
mvn test
```

## License

MIT
