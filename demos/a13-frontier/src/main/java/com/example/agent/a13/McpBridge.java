package com.example.agent.a13;

import com.example.agent.core.model.ToolCall;
import com.example.agent.core.model.ToolDefinition;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * MCP 形状的内存桥：把已有 A2 ToolRegistry 暴露为 MCP 的
 * initialize / notifications/initialized / tools/list / tools/call。
 *
 * <p>只演示协议消息形状与工具映射，不实现 stdio / Streamable HTTP 传输，
 * 也不代表完整 MCP 规范实现；真实服务端见番外 X1。</p>
 */
public final class McpBridge {

    public static final String DEFAULT_PROTOCOL_VERSION = "2025-06-18";
    public static final Set<String> SUPPORTED_PROTOCOL_VERSIONS =
            Set.of("2024-11-05", "2025-03-26", "2025-06-18");

    private final ToolRegistry registry;
    private final ObjectMapper mapper;
    private final String serverName;
    private final String serverVersion;

    public McpBridge(ToolRegistry registry, ObjectMapper mapper,
                     String serverName, String serverVersion) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.serverName = requireText(serverName, "serverName");
        this.serverVersion = requireText(serverVersion, "serverVersion");
    }

    /**
     * 处理一条 JSON-RPC 消息；notification 返回 null，其余返回带 id 的 result/error。
     */
    public JsonNode handle(JsonNode message) {
        JsonRpc2.Request request;
        try {
            request = JsonRpc2.parseRequest(message);
        } catch (JsonRpc2.RpcException e) {
            return JsonRpc2.buildError(mapper, null, e.code(), e.getMessage(), e.data());
        }
        if (request.isNotification()) {
            // notifications/initialized 等通知不需要响应；未知通知按规范忽略。
            return null;
        }
        try {
            JsonNode result = switch (request.method()) {
                case "initialize" -> initialize(request.params());
                case "tools/list" -> listTools();
                case "tools/call" -> callTool(request.params());
                default -> throw new JsonRpc2.RpcException(
                        JsonRpc2.METHOD_NOT_FOUND, "未实现的方法: " + request.method());
            };
            return JsonRpc2.buildResult(mapper, request.id(), result);
        } catch (JsonRpc2.RpcException e) {
            return JsonRpc2.buildError(mapper, request.id(), e.code(), e.getMessage(), e.data());
        } catch (RuntimeException e) {
            return JsonRpc2.buildError(mapper, request.id(), JsonRpc2.INTERNAL_ERROR,
                    "内部错误: " + e.getMessage(), null);
        }
    }

    private ObjectNode initialize(JsonNode params) {
        String requested = null;
        if (params != null && params.isObject()) {
            JsonNode version = params.get("protocolVersion");
            if (version != null && version.isTextual()) {
                requested = version.asText();
            }
        }
        String negotiated = requested != null && SUPPORTED_PROTOCOL_VERSIONS.contains(requested)
                ? requested : DEFAULT_PROTOCOL_VERSION;
        ObjectNode result = mapper.createObjectNode();
        result.put("protocolVersion", negotiated);
        ObjectNode capabilities = result.putObject("capabilities");
        capabilities.putObject("tools").put("listChanged", false);
        ObjectNode serverInfo = result.putObject("serverInfo");
        serverInfo.put("name", serverName);
        serverInfo.put("version", serverVersion);
        return result;
    }

    private ObjectNode listTools() {
        ArrayNode tools = mapper.createArrayNode();
        for (ToolDefinition definition : registry.definitions()) {
            ToolDefinition.Function fn = definition.function();
            ObjectNode tool = mapper.createObjectNode();
            tool.put("name", fn.name());
            tool.put("description", fn.description() == null ? "" : fn.description());
            JsonNode schema = fn.parameters();
            tool.set("inputSchema", schema == null || schema.isNull()
                    ? mapper.createObjectNode().put("type", "object") : schema.deepCopy());
            tools.add(tool);
        }
        ObjectNode result = mapper.createObjectNode();
        result.set("tools", tools);
        return result;
    }

    private ObjectNode callTool(JsonNode params) {
        if (params == null || !params.isObject()) {
            throw new JsonRpc2.RpcException(JsonRpc2.INVALID_PARAMS, "tools/call 的 params 必须是对象");
        }
        JsonNode nameNode = params.get("name");
        if (nameNode == null || !nameNode.isTextual() || nameNode.asText().isBlank()) {
            throw new JsonRpc2.RpcException(JsonRpc2.INVALID_PARAMS, "tools/call 缺少字符串 name");
        }
        String name = nameNode.asText();
        JsonNode arguments = params.get("arguments");
        if (arguments == null || arguments.isNull()) {
            arguments = mapper.createObjectNode();
        } else if (!arguments.isObject()) {
            throw new JsonRpc2.RpcException(JsonRpc2.INVALID_PARAMS, "tools/call 的 arguments 必须是对象");
        }
        boolean known = registry.definitions().stream()
                .anyMatch(definition -> definition.function().name().equals(name));
        if (!known) {
            throw new JsonRpc2.RpcException(JsonRpc2.INVALID_PARAMS, "未知工具: " + name);
        }
        String text = registry.execute(new ToolCall("mcp-call", "function",
                new ToolCall.Function(name, arguments.toString())));
        // MCP 约定：工具执行错误放在 result 中并置 isError=true；协议级错误才用 error 对象。
        ObjectNode result = mapper.createObjectNode();
        ArrayNode content = result.putArray("content");
        ObjectNode item = content.addObject();
        item.put("type", "text");
        item.put("text", text);
        result.put("isError", text.startsWith("ERROR:"));
        return result;
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
        return value;
    }
}
