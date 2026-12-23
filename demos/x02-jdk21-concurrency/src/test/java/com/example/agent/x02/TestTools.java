package com.example.agent.x02;

import com.example.agent.core.model.ToolCall;
import com.example.agent.core.tool.SideEffect;
import com.example.agent.core.tool.Tool;
import com.example.agent.core.tool.ToolAttributes;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Function;

final class TestTools {

    private TestTools() {
    }

    static ToolCall call(String id, String name) {
        return new ToolCall(id, "function", new ToolCall.Function(name, "{}"));
    }

    static Tool tool(String name, SideEffect sideEffect, boolean idempotent,
                     Function<JsonNode, String> body) {
        return new Tool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return "测试工具 " + name;
            }

            @Override
            public JsonNode parameters() {
                return JsonNodeFactory.instance.objectNode().put("type", "object");
            }

            @Override
            public String execute(JsonNode arguments) throws Exception {
                return body.apply(arguments);
            }
        };
    }

    static ToolAttributes attrs(SideEffect sideEffect, boolean idempotent) {
        return new ToolAttributes() {
            @Override
            public SideEffect sideEffect() {
                return sideEffect;
            }

            @Override
            public boolean idempotent() {
                return idempotent;
            }
        };
    }

    static ToolCallable callable(String name, Callable<String> operation) {
        return new ToolCallable(name, operation);
    }

    record ToolCallable(String name, Callable<String> operation) {
    }
}
