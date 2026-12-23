package com.example.agent.core.plan;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.tool.ToolRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Plan-and-Execute：先规划步骤，再逐步用受保护的 ReAct 循环执行，
 * 最后把各步骤结果汇总成草稿回答。预算在步骤间共享，死循环检测按步骤独立。
 */
public final class PlanExecuteAgent {

    public enum StopReason {COMPLETED, STEP_STOPPED, BUDGET_EXCEEDED}

    public record StepOutcome(PlanStep step, GuardedAgent.RunResult result) {
    }

    public record RunResult(Plan plan, List<StepOutcome> outcomes,
                            String finalAnswer, StopReason stopReason) {
        public boolean completed() {
            return stopReason == StopReason.COMPLETED;
        }
    }

    private static final String STEP_SYSTEM_PROMPT =
            "你是执行单个规划步骤的助手。只完成当前步骤，需要工具就调用；不要偏离步骤，也不要编造结果。";
    private static final String SYNTHESIS_SYSTEM_PROMPT =
            "你是规划执行汇总助手。只根据各步骤实际结果回答总目标；结果不足时说明缺少什么，不要编造。";

    private final Planner planner;
    private final ChatModel model;
    private final ToolRegistry tools;
    private final ExecutionBudget budget;
    private final int maxRepeatedToolCalls;

    public PlanExecuteAgent(Planner planner, ChatModel model, ToolRegistry tools,
                            ExecutionBudget budget, int maxRepeatedToolCalls) {
        if (maxRepeatedToolCalls < 1) {
            throw new IllegalArgumentException("maxRepeatedToolCalls 必须 >= 1");
        }
        this.planner = Objects.requireNonNull(planner, "planner");
        this.model = Objects.requireNonNull(model, "model");
        this.tools = Objects.requireNonNull(tools, "tools");
        this.budget = Objects.requireNonNull(budget, "budget");
        this.maxRepeatedToolCalls = maxRepeatedToolCalls;
    }

    public RunResult run(String goal) {
        Plan plan = planner.plan(goal);
        List<StepOutcome> outcomes = new ArrayList<>();

        for (PlanStep step : plan.steps()) {
            String stepInput = buildStepInput(goal, outcomes, step);
            GuardedAgent.RunResult stepResult = new GuardedAgent(
                    model, tools, STEP_SYSTEM_PROMPT, budget,
                    new LoopDetector(maxRepeatedToolCalls)).run(stepInput);
            outcomes.add(new StepOutcome(step, stepResult));
            if (!stepResult.succeeded()) {
                return new RunResult(plan, List.copyOf(outcomes), null,
                        StopReason.STEP_STOPPED);
            }
        }

        List<Message> messages = List.of(
                Message.system(SYNTHESIS_SYSTEM_PROMPT),
                Message.user(buildSynthesisInput(goal, outcomes)));
        try {
            budget.recordModelCall(messages);
        } catch (ExecutionBudget.ExceededException e) {
            return new RunResult(plan, List.copyOf(outcomes), null,
                    StopReason.BUDGET_EXCEEDED);
        }
        ChatResponse response = model.chat(messages, List.of());
        String answer = response.firstMessage().content();
        return new RunResult(plan, List.copyOf(outcomes),
                answer == null ? "" : answer.trim(), StopReason.COMPLETED);
    }

    private static String buildStepInput(String goal, List<StepOutcome> outcomes, PlanStep step) {
        StringBuilder sb = new StringBuilder("总目标：").append(goal).append("\n\n已完成步骤与结果：\n");
        if (outcomes.isEmpty()) {
            sb.append("（无）\n");
        } else {
            for (StepOutcome outcome : outcomes) {
                String answer = outcome.result().answer() == null ? "" : outcome.result().answer();
                sb.append(outcome.step().index()).append(". ")
                        .append(outcome.step().objective()).append(" => ")
                        .append(answer).append('\n');
            }
        }
        sb.append("\n当前步骤（第 ").append(step.index()).append(" 步）：")
                .append(step.objective());
        return sb.toString();
    }

    private static String buildSynthesisInput(String goal, List<StepOutcome> outcomes) {
        StringBuilder sb = new StringBuilder("总目标：").append(goal).append("\n\n各步骤结果：\n");
        for (StepOutcome outcome : outcomes) {
            String answer = outcome.result().answer() == null ? "" : outcome.result().answer();
            sb.append(outcome.step().index()).append(". ")
                    .append(outcome.step().objective()).append(" => ")
                    .append(answer).append('\n');
        }
        sb.append("\n请综合以上结果回答总目标。");
        return sb.toString();
    }
}
