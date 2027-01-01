package com.suraj.groundly.query.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * A small HTTP server for tests. Each path answers with a fixed reply or a function of the request,
 * and every call is recorded.
 */
public final class StubServer implements AutoCloseable {

    /** A request the server received. */
    public record Call(
            String method,
            String path,
            String query,
            Map<String, List<String>> headers,
            String body) {

        public String header(String name) {
            return headers.entrySet().stream()
                    .filter(entry -> entry.getKey().equalsIgnoreCase(name))
                    .map(entry -> entry.getValue().get(0))
                    .findFirst()
                    .orElse(null);
        }
    }

    /** What the server sends back. */
    public record Reply(int status, String contentType, String body) {

        public static Reply json(String body) {
            return new Reply(200, "application/json", body);
        }
    }

    private static final Reply NOT_FOUND =
            new Reply(404, "application/json", "{\"error\":\"not found\"}");

    private final HttpServer server;
    private final Map<String, Function<Call, Reply>> handlers = new ConcurrentHashMap<>();
    private final List<Call> calls = new CopyOnWriteArrayList<>();

    public StubServer() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        server.createContext("/", this::handle);
        server.start();
    }

    public StubServer reply(String path, int status, String contentType, String body) {
        Reply reply = new Reply(status, contentType, body);
        handlers.put(path, call -> reply);
        return this;
    }

    public StubServer handle(String path, Function<Call, Reply> handler) {
        handlers.put(path, handler);
        return this;
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public List<Call> calls() {
        return calls;
    }

    public List<Call> calls(String path) {
        return calls.stream().filter(call -> call.path().equals(path)).toList();
    }

    public void reset() {
        calls.clear();
        handlers.clear();
    }

    private void handle(HttpExchange exchange) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Call call =
                new Call(
                        exchange.getRequestMethod(),
                        exchange.getRequestURI().getPath(),
                        exchange.getRequestURI().getRawQuery(),
                        Map.copyOf(exchange.getRequestHeaders()),
                        body);
        calls.add(call);
        Reply reply;
        try {
            reply = handlers.getOrDefault(call.path(), any -> NOT_FOUND).apply(call);
        } catch (RuntimeException exception) {
            reply = new Reply(500, "text/plain", String.valueOf(exception.getMessage()));
        }
        byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", reply.contentType());
        exchange.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
