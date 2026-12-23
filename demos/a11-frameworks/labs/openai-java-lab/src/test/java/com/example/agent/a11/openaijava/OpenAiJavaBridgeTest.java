package com.example.agent.a11.openaijava;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenAiJavaBridgeTest {

    private HttpServer server;
    private final AtomicReference<String> requestPath = new AtomicReference<>("");
    private final AtomicReference<String> requestBody = new AtomicReference<>("");

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        requestPath.set(exchange.getRequestURI().getPath());
        requestBody.set(new String(exchange.getRequestBody().readAllBytes(),
                StandardCharsets.UTF_8));
        String json = """
                {"id":"chatcmpl-1","object":"chat.completion","created":1700000000,
                 "model":"demo-model",
                 "choices":[{"index":0,"message":{"role":"assistant","content":"openai-java 回答"},
                             "finish_reason":"stop"}],
                 "usage":{"prompt_tokens":10,"completion_tokens":5,"total_tokens":15}}
                """;
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    @Test
    void callsChatCompletionsThroughOfficialSdk() {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
        try (OpenAiJavaBridge bridge = new OpenAiJavaBridge(baseUrl, "test-key", "demo-model")) {
            OpenAiJavaBridge.Answer answer = bridge.ask("你是售后客服", "退款政策？");

            assertEquals("openai-java 回答", answer.text());
            assertEquals(10L, answer.inputTokens());
            assertEquals(5L, answer.outputTokens());
        }
        assertTrue(requestPath.get().endsWith("/chat/completions"), requestPath.get());
        String body = requestBody.get();
        assertTrue(body.contains("demo-model"), body);
        assertTrue(body.contains("system"), body);
        assertTrue(body.contains("你是售后客服"), body);
        assertTrue(body.contains("退款政策？"), body);
    }
}
