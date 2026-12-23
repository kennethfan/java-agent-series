package com.example.agent.core.model;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 发给模型的工具声明（OpenAI tools 数组中的一项）。
 */
public record ToolDefinition(String type, Function function) {

    public static ToolDefinition of(String name, String description, JsonNode parameters) {
        return new ToolDefinition("function", new Function(name, description, parameters));
    }

    public record Function(String name, String description, JsonNode parameters) {
    }
}
