package com.example.agent.core.eval;

/**
 * 被评测目标：输入问题返回回答、工具调用序列与可选 Span。
 */
public interface EvalTarget {

    AgentRunOutput run(String input);
}
