package com.example.agent.core.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 对话消息，字段与 OpenAI Chat Completions 协议对齐。
 *
 * @param role        system / user / assistant / tool
 * @param content     消息文本
 * @param toolCallId  role=tool 时，对应 assistant 返回的 tool_call id
 * @param toolCalls   role=assistant 时，模型请求调用的工具列表
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record Message(
        String role,
        String content,
        @JsonProperty("tool_call_id") String toolCallId,
        @JsonProperty("tool_calls") List<ToolCall> toolCalls
) {

    public Message {
        // 模型请求调用工具时 content 常为 null，回传请求时统一给空串，兼容更多厂商实现。
        if ("assistant".equals(role) && content == null && toolCalls != null && !toolCalls.isEmpty()) {
            content = "";
        }
    }

    public static Message system(String content) {
        return new Message("system", content, null, null);
    }

    public static Message user(String content) {
        return new Message("user", content, null, null);
    }

    public static Message assistant(String content, List<ToolCall> toolCalls) {
        return new Message("assistant", content, null,
                (toolCalls == null || toolCalls.isEmpty()) ? null : List.copyOf(toolCalls));
    }

    public static Message tool(String toolCallId, String content) {
        return new Message("tool", content, toolCallId, null);
    }
}
