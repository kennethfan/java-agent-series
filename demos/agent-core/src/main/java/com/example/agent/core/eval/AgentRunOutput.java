package com.example.agent.core.eval;

import com.example.agent.core.obs.TraceSpan;

import java.util.List;

/**
 * 被评测目标的一次运行输出：回答、工具调用序列、以及可选的追踪 Span。
 */
public record AgentRunOutput(String answer, List<String> toolSequence, List<TraceSpan> spans) {

    public AgentRunOutput {
        if (answer == null) {
            throw new IllegalArgumentException("answer 不能为 null");
        }
        if (toolSequence == null) {
            toolSequence = List.of();
        } else {
            for (String tool : toolSequence) {
                if (tool == null || tool.isBlank()) {
                    throw new IllegalArgumentException("toolSequence 不能包含空工具名");
                }
            }
            toolSequence = List.copyOf(toolSequence);
        }
        spans = spans == null ? List.of() : List.copyOf(spans);
    }

    public static AgentRunOutput of(String answer, List<String> toolSequence) {
        return new AgentRunOutput(answer, toolSequence, List.of());
    }
}
