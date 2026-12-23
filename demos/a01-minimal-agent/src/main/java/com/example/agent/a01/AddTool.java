package com.example.agent.a01;

import com.example.agent.core.tool.Tool;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * 计算器工具：返回 a + b 的结果。
 */
public class AddTool implements Tool {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public String name() {
        return "add";
    }

    @Override
    public String description() {
        return "计算两个数字之和，返回计算结果的文本";
    }

    @Override
    public JsonNode parameters() {
        ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        ObjectNode properties = schema.putObject("properties");
        properties.putObject("a").put("type", "number").put("description", "第一个加数");
        properties.putObject("b").put("type", "number").put("description", "第二个加数");
        schema.putArray("required").add("a").add("b");
        return schema;
    }

    @Override
    public String execute(JsonNode arguments) {
        if (!arguments.hasNonNull("a") || !arguments.hasNonNull("b")) {
            throw new IllegalArgumentException("缺少参数 a 或 b");
        }
        double result = arguments.get("a").asDouble() + arguments.get("b").asDouble();
        if (Double.isFinite(result) && result == Math.rint(result) && Math.abs(result) < 1e15) {
            return String.valueOf((long) result);
        }
        return String.valueOf(result);
    }
}
