package com.example.agent.x01;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpStdioServerTest {

    @Test
    @Timeout(value = 40, unit = TimeUnit.SECONDS)
    void stdioSubprocessSpeaksMcpAndKeepsStdoutClean() {
        McpSyncClient client = McpTestClients.stdioClient();
        try {
            McpSchema.InitializeResult init = client.initialize();
            assertEquals(DemoMcpServer.SERVER_NAME, init.serverInfo().name());
            McpSchema.ListToolsResult tools = client.listTools();
            assertEquals(3, tools.tools().size());
            assertTrue(tools.tools().stream().anyMatch(tool -> tool.name().equals("search_docs")));
            assertTrue(tools.tools().stream().anyMatch(tool -> tool.name().equals("get_doc")));
            assertTrue(tools.tools().stream().anyMatch(tool -> tool.name().equals("create_ticket")));

            McpSchema.CallToolResult result = client.callTool(McpSchema.CallToolRequest
                    .builder("search_docs")
                    .arguments(Map.of("query", "stdio"))
                    .build());
            assertFalse(Boolean.TRUE.equals(result.isError()));
            assertTrue(McpTestClients.firstText(result).contains("d02"));
        } finally {
            client.closeGracefully();
        }
    }
}
