package com.example.agent.core.plan;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import com.example.agent.core.tool.ToolRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 带预算和重复调用检测的 ReAct 循环。
 * 与 A1 的 Agent 相比：每次模型调用计入 token 与次数预算；
 * 每次工具调用计入次数预算，并检测重复调用；超限时返回结构化停止原因。
 */
public final class GuardedAgent {

    public enum StopReason {
        COMPLETED, MODEL_CALL_LIMIT, TOOL_CALL_LIMIT, TOKEN_BUDGET, LOOP_DETECTED
    }

    public record RunResult(String answer, List<Message> transcript, StopReason stopReason, int steps) {
        public boolean succeeded() {
            return stopReason == StopReason.COMPLETED;
        }
    }

    private final ChatModel model;
    private final ToolRegistry tools;
    private final String systemPrompt;
    private final ExecutionBudget budget;
    private final LoopDetector loopDetector;

    public GuardedAgent(ChatModel model, ToolRegistry tools, String systemPrompt,
                        ExecutionBudget budget, LoopDetector loopDetector) {
        this.model = Objects.requireNonNull(model, "model");
        this.tools = Objects.requireNonNull(tools, "tools");
        this.systemPrompt = systemPrompt == null ? "" : systemPrompt;
        this.budget = Objects.requireNonNull(budget, "budget");
        this.loopDetector = Objects.requireNonNull(loopDetector, "loopDetector");
    }

    public RunResult run(String userInput) {
        Objects.requireNonNull(userInput, "userInput");
        List<Message> transcript = new ArrayList<>();
        transcript.add(Message.system(systemPrompt));
        transcript.add(Message.user(userInput));
        int steps = 0;

        while (true) {
            try {
                budget.recordModelCall(List.copyOf(transcript));
            } catch (ExecutionBudget.ExceededException e) {
                StopReason reason = e.limit() == ExecutionBudget.Limit.TOKENS
                        ? StopReason.TOKEN_BUDGET : StopReason.MODEL_CALL_LIMIT;
                return new RunResult(null, List.copyOf(transcript), reason, steps);
            }

            ChatResponse response = model.chat(List.copyOf(transcript), tools.definitions());
            steps++;
            Message assistant = response.firstMessage();
            transcript.add(assistant);

            List<ToolCall> calls = assistant.toolCalls();
            if (calls == null || calls.isEmpty()) {
                return new RunResult(assistant.content(), List.copyOf(transcript),
                        StopReason.COMPLETED, steps);
            }

            for (ToolCall call : calls) {
                try {
                    budget.recordToolCall();
                } catch (ExecutionBudget.ExceededException e) {
                    return new RunResult(null, List.copyOf(transcript),
                            StopReason.TOOL_CALL_LIMIT, steps);
                }
                if (loopDetector.record(call)) {
                    return new RunResult(null, List.copyOf(transcript),
                            StopReason.LOOP_DETECTED, steps);
                }
                transcript.add(Message.tool(call.id(), tools.execute(call)));
            }
        }
    }
}
