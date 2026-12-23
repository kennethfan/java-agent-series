package com.example.agent.core.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 模型返回的一次工具调用。
 *
 * @param id       调用唯一标识，回填 tool 消息时必须原样带回
 * @param type     固定为 "function"
 * @param function 函数名与参数（arguments 是 JSON 字符串）
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ToolCall(String id, String type, Function function) {

    public ToolCall {
        if (type == null || type.isBlank()) {
            type = "function";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Function(String name, String arguments) {
    }
}
