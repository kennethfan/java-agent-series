package com.example.agent.core.agent;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import com.example.agent.core.tool.ToolRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 最小 Agent：模型决策 -> 执行工具 -> 把结果喂回模型，直到模型不再请求工具。
 */
public final class Agent {

    public static final int DEFAULT_MAX_STEPS = 10;

    private final ChatModel model;
    private final ToolRegistry tools;
    private final String systemPrompt;
    private final int maxSteps;

    public Agent(ChatModel model, ToolRegistry tools, String systemPrompt) {
        this(model, tools, systemPrompt, DEFAULT_MAX_STEPS);
    }

    public Agent(ChatModel model, ToolRegistry tools, String systemPrompt, int maxSteps) {
        this.model = Objects.requireNonNull(model, "model");
        this.tools = Objects.requireNonNull(tools, "tools");
        this.systemPrompt = systemPrompt == null ? "" : systemPrompt;
        if (maxSteps < 1) {
            throw new IllegalArgumentException("maxSteps 必须 >= 1");
        }
        this.maxSteps = maxSteps;
    }

    public AgentResult run(String userInput) {
        Objects.requireNonNull(userInput, "userInput");

        List<Message> transcript = new ArrayList<>();
        transcript.add(Message.system(systemPrompt));
        transcript.add(Message.user(userInput));

        for (int step = 1; step <= maxSteps; step++) {
            // 每一轮都把「至今为止的全部消息 + 工具声明」交给模型决策
            ChatResponse response = model.chat(List.copyOf(transcript), tools.definitions());
            Message assistant = response.firstMessage();
            transcript.add(assistant);

            List<ToolCall> calls = assistant.toolCalls();
            if (calls == null || calls.isEmpty()) {
                // 不再请求工具，说明模型给出了最终回答
                return new AgentResult(assistant.content(), List.copyOf(transcript), step, false);
            }
            // 逐个执行工具，并把结果按 tool_call_id 回填
            for (ToolCall call : calls) {
                transcript.add(Message.tool(call.id(), tools.execute(call)));
            }
        }
        return new AgentResult(null, List.copyOf(transcript), maxSteps, true);
    }
}
