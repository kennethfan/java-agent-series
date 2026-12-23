package com.example.agent.a13;

import com.example.agent.core.tool.SideEffect;
import com.example.agent.core.tool.Tool;
import com.example.agent.core.tool.ToolAttributes;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

final class FrontierTestSupport {

    private FrontierTestSupport() {
    }

    static Tool echoTool(ObjectMapper mapper) {
        ObjectNode schema = mapper.createObjectNode();
        schema.put("type", "object");
        schema.putArray("required").add("text");
        schema.putObject("properties").putObject("text").put("type", "string");
        return new Tool() {
            @Override
            public String name() {
                return "echo";
            }

            @Override
            public String description() {
                return "返回输入文本（测试工具）";
            }

            @Override
            public JsonNode parameters() {
                return schema;
            }

            @Override
            public String execute(JsonNode arguments) {
                JsonNode text = arguments.get("text");
                if (text == null || !text.isTextual() || text.asText().isBlank()) {
                    throw new IllegalArgumentException("text 必须是非空字符串");
                }
                return "echo:" + text.asText();
            }
        };
    }
}
