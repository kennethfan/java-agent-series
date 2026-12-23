package com.example.agent.core.tool;

import com.example.agent.core.model.ToolCall;
import com.example.agent.core.model.ToolDefinition;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 工具注册表：负责登记工具、导出工具声明、执行模型请求的调用。
 */
public class ToolRegistry {

    private static final int MAX_RESULT_CHARS = 8000;

    private final Map<String, Tool> tools = new LinkedHashMap<>();
    private final ObjectMapper mapper;

    public ToolRegistry(ObjectMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    public ToolRegistry register(Tool tool) {
        Objects.requireNonNull(tool, "tool");
        if (tools.putIfAbsent(tool.name(), tool) != null) {
            throw new IllegalArgumentException("工具重复注册: " + tool.name());
        }
        return this;
    }

    /** 转成发给模型的 tools 字段。 */
    public List<ToolDefinition> definitions() {
        List<ToolDefinition> list = new ArrayList<>(tools.size());
        for (Tool tool : tools.values()) {
            list.add(ToolDefinition.of(tool.name(), tool.description(), tool.parameters()));
        }
        return List.copyOf(list);
    }

    /**
     * 执行一次工具调用。任何错误都转成文本返回给模型，而不是让整个 Agent 崩掉。
     */
    public String execute(ToolCall call) {
        if (call == null || call.function() == null) {
            return "ERROR: 非法的工具调用";
        }
        String name = call.function().name();
        Tool tool = tools.get(name);
        if (tool == null) {
            return "ERROR: 未知工具 " + name;
        }
        JsonNode args;
        try {
            String raw = call.function().arguments();
            args = (raw == null || raw.isBlank()) ? mapper.createObjectNode() : mapper.readTree(raw);
        } catch (Exception e) {
            return "ERROR: 工具参数不是合法 JSON: " + e.getMessage();
        }
        try {
            String result = tool.execute(args);
            return abbreviate(result == null ? "" : result);
        } catch (Exception e) {
            return "ERROR: 工具执行失败: " + e.getMessage();
        }
    }

    private static String abbreviate(String result) {
        if (result.length() <= MAX_RESULT_CHARS) {
            return result;
        }
        return result.substring(0, MAX_RESULT_CHARS)
                + "\n...（结果过长，已截断，共 " + result.length() + " 字符）";
    }
}
