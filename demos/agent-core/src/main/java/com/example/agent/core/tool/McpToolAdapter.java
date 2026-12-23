package com.example.agent.core.tool;

import com.example.agent.core.model.ToolDefinition;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * MCP {@code tools/list} 结果到本地 {@link ToolDefinition} 的最薄适配层。
 *
 * <p>MCP 工具描述形如：
 * {@code {"name": "...", "description": "...", "inputSchema": {...}}}，
 * 与 OpenAI 的 function 声明在字段上几乎一一对应。</p>
 */
public final class McpToolAdapter {

    private McpToolAdapter() {
    }

    public static List<ToolDefinition> fromToolList(JsonNode tools) {
        if (tools == null || !tools.isArray()) {
            throw new IllegalArgumentException("MCP tools/list 的 tools 字段必须是数组");
        }
        List<ToolDefinition> result = new ArrayList<>(tools.size());
        for (JsonNode tool : tools) {
            result.add(toToolDefinition(tool));
        }
        return List.copyOf(result);
    }

    public static ToolDefinition toToolDefinition(JsonNode mcpTool) {
        if (mcpTool == null || !mcpTool.path("name").isTextual()
                || mcpTool.path("name").asText().isBlank()) {
            throw new IllegalArgumentException("MCP 工具缺少 name");
        }
        String name = mcpTool.get("name").asText();
        String description = mcpTool.path("description").asText("");
        JsonNode schema = mcpTool.get("inputSchema");
        if (schema == null || !schema.isObject()) {
            schema = JsonNodeFactory.instance.objectNode().put("type", "object");
        }
        return ToolDefinition.of(name, description, schema);
    }
}
