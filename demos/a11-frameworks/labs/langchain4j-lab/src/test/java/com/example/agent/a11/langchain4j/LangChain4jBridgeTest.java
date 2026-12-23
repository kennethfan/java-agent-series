package com.example.agent.a11.langchain4j;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.model.openai.OpenAiChatModel;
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

class LangChain4jBridgeTest {

    private HttpServer server;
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
        requestBody.set(new String(exchange.getRequestBody().readAllBytes(),
                StandardCharsets.UTF_8));
        String json = """
                {"id":"cmpl-1","model":"demo-model",
                 "choices":[{"index":0,"message":{"role":"assistant","content":"langchain4j 回答"},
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
    void callsOpenAiCompatibleEndpointThroughLangChain4j() {
        OpenAiChatModel client = OpenAiChatModel.builder()
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1")
                .apiKey("test-key")
                .modelName("demo-model")
                .build();

        String answer = new LangChain4jBridge(client).ask("你是售后客服", "退款政策？");

        assertEquals("langchain4j 回答", answer);
        String body = requestBody.get();
        assertTrue(body.contains("demo-model"), body);
        assertTrue(body.contains("\"system\""), body);
        assertTrue(body.contains("你是售后客服"), body);
        assertTrue(body.contains("退款政策？"), body);
    }
}
