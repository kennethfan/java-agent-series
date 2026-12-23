package com.example.agent.a13;

import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class McpBridgeTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void negotiatesAndExposesToolRegistryOverJsonRpcShapes() throws Exception {
        ToolRegistry registry = new ToolRegistry(mapper)
                .register(FrontierTestSupport.echoTool(mapper));
        McpBridge bridge = new McpBridge(registry, mapper, "test-server", "1.2.3");

        ObjectNode initParams = (ObjectNode) mapper.readTree(
                "{\"protocolVersion\":\"2025-03-26\",\"capabilities\":{},\"clientInfo\":{\"name\":\"t\",\"version\":\"1\"}}");
        JsonNode init = bridge.handle(JsonRpc2.buildRequest(mapper,
                mapper.getNodeFactory().numberNode(1), "initialize", initParams));
        assertEquals("2.0", init.path("jsonrpc").asText());
        assertEquals(1, init.path("id").asInt());
        assertEquals("2025-03-26", init.path("result").path("protocolVersion").asText());
        assertEquals("test-server", init.path("result").path("serverInfo").path("name").asText());
        assertFalse(init.path("result").path("capabilities").path("tools").path("listChanged").asBoolean());

        JsonNode unsupported = bridge.handle(JsonRpc2.buildRequest(mapper,
                mapper.getNodeFactory().textNode("init-2"), "initialize",
                mapper.createObjectNode().put("protocolVersion", "1999-01-01")));
        assertEquals("2025-06-18", unsupported.path("result").path("protocolVersion").asText());
        assertEquals("init-2", unsupported.path("id").asText());

        JsonNode list = bridge.handle(JsonRpc2.buildRequest(mapper,
                mapper.getNodeFactory().numberNode(2), "tools/list", mapper.createObjectNode()));
        JsonNode tool = list.path("result").path("tools").get(0);
        assertEquals("echo", tool.path("name").asText());
        assertEquals("object", tool.path("inputSchema").path("type").asText());
        assertTrue(tool.path("inputSchema").path("required").get(0).asText().equals("text"));

        ObjectNode callParams = (ObjectNode) mapper.readTree(
                "{\"name\":\"echo\",\"arguments\":{\"text\":\"hi\"}}");
        JsonNode called = bridge.handle(JsonRpc2.buildRequest(mapper,
                mapper.getNodeFactory().numberNode(3), "tools/call", callParams));
        assertFalse(called.path("result").path("isError").asBoolean());
        assertEquals("echo:hi", called.path("result").path("content").get(0).path("text").asText());

        ObjectNode badArgs = (ObjectNode) mapper.readTree(
                "{\"name\":\"echo\",\"arguments\":{}}");
        JsonNode failed = bridge.handle(JsonRpc2.buildRequest(mapper,
                mapper.getNodeFactory().numberNode(4), "tools/call", badArgs));
        assertTrue(failed.has("result"));
        assertTrue(failed.path("result").path("isError").asBoolean());
        assertTrue(failed.path("result").path("content").get(0).path("text").asText().startsWith("ERROR:"));
    }

    @Test
    void notificationsReturnNullAndProtocolErrorsUseJsonRpcError() throws Exception {
        ToolRegistry registry = new ToolRegistry(mapper)
                .register(FrontierTestSupport.echoTool(mapper));
        McpBridge bridge = new McpBridge(registry, mapper, "test-server", "1.0.0");

        assertNull(bridge.handle(JsonRpc2.buildNotification(mapper,
                "notifications/initialized", mapper.createObjectNode())));

        JsonNode unknown = bridge.handle(JsonRpc2.buildRequest(mapper,
                mapper.getNodeFactory().numberNode(9), "resources/list", mapper.createObjectNode()));
        assertEquals(JsonRpc2.METHOD_NOT_FOUND, unknown.path("error").path("code").asInt());
        assertEquals(9, unknown.path("id").asInt());

        ObjectNode unknownTool = (ObjectNode) mapper.readTree(
                "{\"name\":\"missing\",\"arguments\":{}}");
        JsonNode unknownToolResult = bridge.handle(JsonRpc2.buildRequest(mapper,
                mapper.getNodeFactory().numberNode(10), "tools/call", unknownTool));
        assertEquals(JsonRpc2.INVALID_PARAMS, unknownToolResult.path("error").path("code").asInt());

        JsonNode invalid = bridge.handle(mapper.readTree("{\"jsonrpc\":\"1.0\",\"id\":1,\"method\":\"tools/list\"}"));
        assertEquals(JsonRpc2.INVALID_REQUEST, invalid.path("error").path("code").asInt());
        assertTrue(invalid.path("id").isNull());

        assertThrows(JsonRpc2.RpcException.class, () -> JsonRpc2.parseRequest(
                mapper.readTree("{\"jsonrpc\":\"2.0\",\"id\":{} ,\"method\":\"x\"}")));
        assertThrows(JsonRpc2.RpcException.class, () -> JsonRpc2.parseRequest(
                mapper.readTree("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"x\",\"params\":3}")));
        assertThrows(JsonRpc2.RpcException.class, () -> JsonRpc2.parseRequest(
                mapper.readTree("{\"jsonrpc\":\"2.0\",\"id\":1}")));
    }
}
