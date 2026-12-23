package com.example.agent.x01;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.client.transport.ServerParameters;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.spec.McpSchema;

final class McpTestClients {

    private McpTestClients() {
    }

    static McpSyncClient stdioClient() {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classpath = System.getProperty("surefire.test.class.path",
                System.getProperty("java.class.path"));
        ServerParameters params = ServerParameters.builder(java)
                .args("-cp", classpath, Main.class.getName(), "--stdio")
                .build();
        StdioClientTransport transport = new StdioClientTransport(params, McpJsonDefaults.getMapper());
        return client(transport);
    }

    static McpSyncClient httpClient(String baseUri) {
        HttpClientStreamableHttpTransport transport = HttpClientStreamableHttpTransport
                .builder(baseUri)
                .endpoint(EmbeddedMcpHttpServer.ENDPOINT)
                .build();
        return client(transport);
    }

    private static McpSyncClient client(io.modelcontextprotocol.spec.McpClientTransport transport) {
        return McpClient.sync(transport)
                .clientInfo(McpSchema.Implementation.builder("x01-test-client", "1.0.0").build())
                .requestTimeout(Duration.ofSeconds(15))
                .initializationTimeout(Duration.ofSeconds(15))
                .build();
    }

    static String firstText(McpSchema.CallToolResult result) {
        if (result.content() == null || result.content().isEmpty()) {
            return "";
        }
        McpSchema.Content content = result.content().get(0);
        if (content instanceof McpSchema.TextContent text) {
            return text.text() == null ? "" : text.text();
        }
        return String.valueOf(content);
    }

    static McpSchema.Tool toolNamed(McpSchema.ListToolsResult tools, String name) {
        List<McpSchema.Tool> list = tools.tools();
        return list.stream().filter(tool -> name.equals(tool.name())).findFirst().orElseThrow();
    }
}
