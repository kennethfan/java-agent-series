package com.example.agent.x01;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpHttpServerTest {

    @Test
    void streamableHttpClientInitializesListsAndCallsTools() throws Exception {
        try (EmbeddedMcpHttpServer server = EmbeddedMcpHttpServer.start("127.0.0.1", 0,
                new LocalToolService());
             McpSyncClient client = McpTestClients.httpClient("http://127.0.0.1:" + server.port())) {
            McpSchema.InitializeResult init = client.initialize();
            assertEquals(DemoMcpServer.SERVER_NAME, init.serverInfo().name());
            assertNotNull(init.protocolVersion());

            McpSchema.ListToolsResult listed = client.listTools();
            assertEquals(3, listed.tools().size());
            McpSchema.Tool search = McpTestClients.toolNamed(listed, "search_docs");
            assertTrue(search.annotations().readOnlyHint());
            assertTrue(search.annotations().idempotentHint());
            assertEquals("object", search.inputSchema().get("type"));
            McpSchema.Tool create = McpTestClients.toolNamed(listed, "create_ticket");
            assertFalse(create.annotations().readOnlyHint());
            assertFalse(create.annotations().idempotentHint());

            McpSchema.CallToolResult found = client.callTool(McpSchema.CallToolRequest
                    .builder("search_docs")
                    .arguments(Map.of("query", "MCP"))
                    .build());
            assertFalse(Boolean.TRUE.equals(found.isError()));
            assertTrue(McpTestClients.firstText(found).contains("d01"));

            McpSchema.CallToolResult doc = client.callTool(McpSchema.CallToolRequest
                    .builder("get_doc")
                    .arguments(Map.of("id", "d01"))
                    .build());
            assertTrue(McpTestClients.firstText(doc).contains("tools/list"));

            McpSchema.CallToolResult created = client.callTool(McpSchema.CallToolRequest
                    .builder("create_ticket")
                    .arguments(Map.of("title", "MCP 接入评审", "severity", "high"))
                    .build());
            assertTrue(McpTestClients.firstText(created).contains("T-1"));

            McpSchema.CallToolResult missing = client.callTool(McpSchema.CallToolRequest
                    .builder("get_doc")
                    .arguments(Map.of("id", "missing"))
                    .build());
            assertTrue(Boolean.TRUE.equals(missing.isError()));
            assertTrue(McpTestClients.firstText(missing).contains("文档不存在"));
        }
    }

    @Test
    void rejectsCrossOriginBrowserRequests() throws Exception {
        try (EmbeddedMcpHttpServer server = EmbeddedMcpHttpServer.start("127.0.0.1", 0,
                new LocalToolService())) {
            String body = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{"
                    + "\"protocolVersion\":\"2025-06-18\",\"capabilities\":{},"
                    + "\"clientInfo\":{\"name\":\"raw\",\"version\":\"1.0\"}}}";
            HttpClient http = HttpClient.newHttpClient();
            HttpRequest evil = HttpRequest.newBuilder(URI.create(server.endpointUrl()))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .header("Origin", "https://evil.example")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = http.send(evil, HttpResponse.BodyHandlers.ofString());
            assertEquals(403, response.statusCode());
            assertFalse(response.body().contains("\"result\""));

            HttpRequest local = HttpRequest.newBuilder(URI.create(server.endpointUrl()))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .header("Origin", "http://localhost:3000")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> ok = http.send(local, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, ok.statusCode());
            assertTrue(ok.body().contains("\"result\""));
        }
    }
}
