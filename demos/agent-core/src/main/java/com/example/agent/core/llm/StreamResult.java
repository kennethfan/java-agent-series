package com.example.agent.core.llm;

import com.example.agent.core.model.ToolCall;

import java.util.List;

/**
 * 一次流式调用的累计结果：文本、聚合后的工具调用与 finish_reason。
 * 文本增量通过回调已实时通知；这里保留完整结果供 Agent 循环/记录使用。
 */
public record StreamResult(String content, List<ToolCall> toolCalls, String finishReason) {

    public StreamResult {
        content = content == null ? "" : content;
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
        finishReason = finishReason == null ? "" : finishReason;
    }
}
