package com.example.agent.core.tool;

import com.example.agent.core.model.ToolDefinition;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class McpToolAdapterTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void mapsMcpToolsListToToolDefinitions() throws Exception {
        JsonNode response = MAPPER.readTree("""
                {"tools":[
                  {"name":"get_order","description":"查询订单",
                   "inputSchema":{"type":"object","properties":{"order_id":{"type":"string"}},"required":["order_id"]}},
                  {"name":"notify","description":"发送通知"}
                ]}
                """);

        List<ToolDefinition> definitions = McpToolAdapter.fromToolList(response.path("tools"));
        assertEquals(2, definitions.size());

        ToolDefinition first = definitions.get(0);
        assertEquals("function", first.type());
        assertEquals("get_order", first.function().name());
        assertEquals("查询订单", first.function().description());
        assertEquals("string",
                first.function().parameters().path("properties").path("order_id").path("type").asText());

        ToolDefinition second = definitions.get(1);
        assertEquals("notify", second.function().name());
        assertEquals("object", second.function().parameters().path("type").asText());
    }

    @Test
    void rejectsMalformedMcpTools() {
        assertThrows(IllegalArgumentException.class,
                () -> McpToolAdapter.fromToolList(JsonNodeFactory.instance.objectNode()));
        assertThrows(IllegalArgumentException.class,
                () -> McpToolAdapter.toToolDefinition(
                        JsonNodeFactory.instance.objectNode().put("description", "没有 name")));
    }
}
