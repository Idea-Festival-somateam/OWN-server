package com.example.own.support;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import tools.jackson.databind.json.JsonMapper;

/** Claude Messages API 흉내. 정해 둔 글을 답으로 준다. */
public class FakeClaudeServer implements AutoCloseable {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final HttpServer server;
    private final AtomicInteger calls = new AtomicInteger();
    private volatile int status = 200;
    private volatile String answer = "";
    private volatile String stopReason = "end_turn";
    private volatile Duration delay = Duration.ZERO;
    private volatile String lastBody;
    private volatile String lastApiKey;

    public FakeClaudeServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.incrementAndGet();
            lastBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            lastApiKey = exchange.getRequestHeaders().getFirst("Authorization");
            try {
                Thread.sleep(delay.toMillis());
            } catch (InterruptedException ignored) {
                // 서버를 닫으면 그냥 끝낸다
            }
            byte[] bytes = JSON.writeValueAsBytes(status == 200 ? message() : Map.of("type", "error", "error",
                    Map.of("type", "api_error", "message", "실패")));
            try (exchange) {
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            } catch (IOException ignored) {
                // 클라이언트가 먼저 끊었다
            }
        });
        server.start();
    }

    private Map<String, Object> message() {
        return Map.of("id", "msg_1", "type", "message", "role", "assistant", "model", "claude-opus-5-6",
                "content", List.of(Map.of("type", "text", "text", answer)), "stop_reason", stopReason,
                "usage", Map.of("input_tokens", 1, "output_tokens", 1));
    }

    public void answer(String text) {
        this.answer = text;
    }

    public void stopReason(String value) {
        this.stopReason = value;
    }

    public void status(int value) {
        this.status = value;
    }

    public void delay(Duration value) {
        this.delay = value;
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public int calls() {
        return calls.get();
    }

    public String lastBody() {
        return lastBody;
    }

    public String lastApiKey() {
        return lastApiKey;
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
