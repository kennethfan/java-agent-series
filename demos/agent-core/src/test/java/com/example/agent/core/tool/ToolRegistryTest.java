package com.example.agent.core.tool;

import com.example.agent.core.model.ToolCall;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolRegistryTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void duplicateRegistrationIsRejected() {
        ToolRegistry registry = new ToolRegistry(MAPPER).register(tool("echo", args -> "ok"));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> registry.register(tool("echo", args -> "ok2")));
        assertTrue(ex.getMessage().contains("重复注册"));
    }

    @Test
    void unknownToolReturnsErrorText() {
        ToolRegistry registry = new ToolRegistry(MAPPER);
        String result = registry.execute(call("nope", "{}"));
        assertTrue(result.startsWith("ERROR: 未知工具"));
    }

    @Test
    void invalidJsonArgumentsReturnErrorText() {
        ToolRegistry registry = new ToolRegistry(MAPPER).register(tool("echo", args -> "ok"));
        String result = registry.execute(call("echo", "{not json"));
        assertTrue(result.startsWith("ERROR: 工具参数不是合法 JSON"));
    }

    @Test
    void toolExceptionIsConvertedToErrorText() {
        ToolRegistry registry = new ToolRegistry(MAPPER).register(tool("boom", args -> {
            throw new IllegalStateException("炸了");
        }));
        String result = registry.execute(call("boom", "{}"));
        assertTrue(result.startsWith("ERROR: 工具执行失败"));
        assertTrue(result.contains("炸了"));
    }

    @Test
    void longResultIsTruncated() {
        ToolRegistry registry = new ToolRegistry(MAPPER).register(tool("long", args -> "x".repeat(9000)));
        String result = registry.execute(call("long", "{}"));
        assertTrue(result.contains("已截断"));
        assertTrue(result.length() < 8200);
    }

    private static ToolCall call(String name, String arguments) {
        return new ToolCall("call_1", "function", new ToolCall.Function(name, arguments));
    }

    @FunctionalInterface
    private interface Executor {
        String execute(JsonNode arguments) throws Exception;
    }

    private static Tool tool(String name, Executor executor) {
        return new Tool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return "test tool";
            }

            @Override
            public JsonNode parameters() {
                return MAPPER.createObjectNode().put("type", "object");
            }

            @Override
            public String execute(JsonNode arguments) throws Exception {
                return executor.execute(arguments);
            }
        };
    }
}
