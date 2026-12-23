package com.example.agent.core.llm;

import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolDefinition;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenAiCompatibleStreamingClientTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private HttpServer server;
    private final AtomicReference<String> requestBody = new AtomicReference<>("");
    private volatile String responseBody;
    private volatile int status = 200;

    @BeforeEach
    void startServer() throws IOException {
        responseBody = "";
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat/completions", this::handle);
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
        if (status >= 400) {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
            return;
        }
        exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
        exchange.sendResponseHeaders(200, 0);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
            out.flush();
        }
    }

    @Test
    void streamsContentDeltasAndAssemblesToolCallFragments() throws Exception {
        responseBody = "data: {\"choices\":[{\"delta\":{\"content\":\"你\"},\"finish_reason\":null}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"content\":\"好\"},\"finish_reason\":null}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_1\","
                + "\"type\":\"function\",\"function\":{\"name\":\"lookup_\",\"arguments\":\"{\\\"order\"}}]},"
                + "\"finish_reason\":null}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,"
                + "\"function\":{\"name\":\"order\",\"arguments\":\"Id\\\":\\\"ORD-1\\\"}\"}}]},"
                + "\"finish_reason\":null}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}\n\n"
                + "data: [DONE]\n\n";
        OpenAiCompatibleStreamingClient client = new OpenAiCompatibleStreamingClient(
                baseUrl(), "test-key", "demo-model", Duration.ofSeconds(2), Duration.ofSeconds(2));
        List<String> deltas = new ArrayList<>();

        StreamResult result = client.stream(List.of(Message.user("你好")), List.of(), deltas::add);

        assertEquals("你好", result.content());
        assertEquals(List.of("你", "好"), deltas);
        assertEquals("tool_calls", result.finishReason());
        assertEquals(1, result.toolCalls().size());
        assertEquals("call_1", result.toolCalls().get(0).id());
        assertEquals("lookup_order", result.toolCalls().get(0).function().name());
        assertEquals("{\"orderId\":\"ORD-1\"}", result.toolCalls().get(0).function().arguments());

        String body = requestBody.get();
        assertTrue(body.contains("\"stream\":true"));
        assertTrue(body.contains("\"model\":\"demo-model\""));
        assertTrue(body.contains("\"content\":\"你好\""));
    }

    @Test
    void mapsHttpErrorsToTypedModelCallException() {
        status = 429;
        responseBody = "{\"error\":\"rate limited\"}";
        OpenAiCompatibleStreamingClient client = new OpenAiCompatibleStreamingClient(
                baseUrl(), "test-key", "demo-model", Duration.ofSeconds(2), Duration.ofSeconds(2));

        ModelCallException rate = assertThrows(ModelCallException.class,
                () -> client.stream(List.of(Message.user("hi")), List.of(), delta -> {
                }));
        assertEquals(ModelCallException.Kind.RATE_LIMITED, rate.kind());
        assertEquals(429, rate.statusCode());
        assertTrue(rate.retryable());
        assertTrue(rate.getMessage().contains("HTTP 429"));

        status = 401;
        responseBody = "{\"error\":\"bad key\"}";
        OpenAiCompatibleStreamingClient second = new OpenAiCompatibleStreamingClient(
                baseUrl(), "bad-key", "demo-model", Duration.ofSeconds(2), Duration.ofSeconds(2));
        ModelCallException auth = assertThrows(ModelCallException.class,
                () -> second.stream(List.of(Message.user("hi")), List.of(), delta -> {
                }));
        assertEquals(ModelCallException.Kind.AUTH_ERROR, auth.kind());
        assertFalse(auth.retryable());
    }

    private String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }
}
