package net.conciergetickets.concierge;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** Local HttpServer that replays queued responses and records requests. */
final class FakeServer implements AutoCloseable {
    record Req(String method, String uri, Headers headers, String body) {}
    record Res(int status, String body, Map<String, String> headers) {}

    final List<Req> requests = new CopyOnWriteArrayList<>();
    private final Deque<Res> responses = new ArrayDeque<>();
    private final HttpServer server;

    FakeServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(new Req(ex.getRequestMethod(), ex.getRequestURI().toString(), ex.getRequestHeaders(), body));
            Res r;
            synchronized (responses) { r = responses.poll(); }
            if (r == null) r = new Res(500, "{\"error\":\"no fake response\"}", Map.of());
            r.headers().forEach((k, v) -> ex.getResponseHeaders().add(k, v));
            byte[] bytes = r.body().getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(r.status(), bytes.length == 0 ? -1 : bytes.length);
            if (bytes.length > 0) ex.getResponseBody().write(bytes);
            ex.close();
        });
        server.start();
    }

    FakeServer enqueue(int status, String body) { return enqueue(status, body, Map.of("Content-Type", "application/json")); }

    FakeServer enqueue(int status, String body, Map<String, String> headers) {
        synchronized (responses) { responses.add(new Res(status, body, headers)); }
        return this;
    }

    ConciergeClient client(int maxRetries) {
        return ConciergeClient.builder().apiKey("conc_test").mcpKey("mcp_test").guildId("123")
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/").maxRetries(maxRetries).build();
    }

    ConciergeClient client() { return client(2); }

    int port() { return server.getAddress().getPort(); }

    @Override
    public void close() { server.stop(0); }
}
