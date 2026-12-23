package com.example.agent.a05;

import com.example.agent.core.context.HeuristicTokenEstimator;
import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.OpenAiCompatibleClient;
import com.example.agent.core.plan.ExecutionBudget;
import com.example.agent.core.plan.LlmPlanner;
import com.example.agent.core.plan.LlmReflector;
import com.example.agent.core.plan.PlanExecuteAgent;
import com.example.agent.core.plan.PlanStep;
import com.example.agent.core.plan.ReflectiveAnswerer;
import com.example.agent.core.tool.AnnotatedTool;
import com.example.agent.core.tool.AnnotatedToolFactory;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * A5 入口：先规划，再逐步执行，最后反思评审（必要时修订一次）。
 * 规划、步骤执行、汇总、评审与修订共享同一个 ExecutionBudget。
 */
public class Main {

    public static void main(String[] args) {
        String apiKey = System.getenv("LLM_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("缺少环境变量 LLM_API_KEY，示例不会发起真实调用。");
            System.err.println("用法（在仓库根目录执行）：");
            System.err.println("  LLM_API_KEY=sk-xxx mvn -q -DskipTests -pl a05-plan-reflect -am package exec:java");
            System.exit(1);
        }
        String baseUrl = envOrDefault("LLM_BASE_URL", "https://api.deepseek.com");
        String modelName = envOrDefault("LLM_MODEL", "deepseek-chat");
        ChatModel model = new OpenAiCompatibleClient(baseUrl, apiKey, modelName);

        ObjectMapper mapper = new ObjectMapper();
        ToolRegistry registry = new ToolRegistry(mapper);
        for (AnnotatedTool tool : AnnotatedToolFactory.from(new TravelTools(), mapper)) {
            registry.register(tool);
        }

        ExecutionBudget budget = new ExecutionBudget(20, 20, 20000, new HeuristicTokenEstimator());
        PlanExecuteAgent planAgent = new PlanExecuteAgent(
                new LlmPlanner(model, mapper, budget), model, registry, budget, 3);

        String goal = args.length > 0
                ? String.join(" ", args)
                : "帮我规划一个杭州三天行程：包含景点建议、天气和预算估算，总预算不超过 2000 元。";

        PlanExecuteAgent.RunResult result;
        try {
            result = planAgent.run(goal);
        } catch (ExecutionBudget.ExceededException e) {
            printBudgetExceeded(e, budget);
            return;
        }

        System.out.println("目标：" + goal);
        System.out.println("计划：");
        for (PlanStep step : result.plan().steps()) {
            System.out.println("  " + step.index() + ". " + step.objective());
        }
        System.out.println("执行：");
        for (PlanExecuteAgent.StepOutcome outcome : result.outcomes()) {
            var run = outcome.result();
            System.out.printf("  第 %d 步：%s（模型调用 %d 次，状态 %s）%n",
                    outcome.step().index(), run.answer() == null ? "（无答案）" : run.answer(),
                    run.steps(), run.stopReason());
        }
        if (!result.completed()) {
            System.out.println("执行未完成，停止原因：" + result.stopReason());
            printBudget(budget);
            return;
        }

        List<String> evidence = new ArrayList<>();
        for (PlanExecuteAgent.StepOutcome outcome : result.outcomes()) {
            evidence.add(outcome.step().objective() + " => "
                    + (outcome.result().answer() == null ? "" : outcome.result().answer()));
        }
        ReflectiveAnswerer reflective = new ReflectiveAnswerer(
                model, new LlmReflector(model, mapper, budget), 1, budget);
        ReflectiveAnswerer.Result finalResult;
        try {
            finalResult = reflective.answer(goal, result.finalAnswer(), evidence);
        } catch (ExecutionBudget.ExceededException e) {
            System.out.println("草稿回答：" + result.finalAnswer());
            printBudgetExceeded(e, budget);
            return;
        }

        System.out.println("\n草稿回答：" + result.finalAnswer());
        System.out.println("评审轮次：" + finalResult.rounds()
                + "，评审通过：" + finalResult.finalReflection().passed()
                + "，遗留问题：" + finalResult.finalReflection().issues());
        System.out.println("最终回答：" + finalResult.answer());
        printBudget(budget);
    }

    private static void printBudgetExceeded(ExecutionBudget.ExceededException e,
                                            ExecutionBudget budget) {
        System.out.println("预算超限（" + e.limit() + "）：" + e.getMessage());
        printBudget(budget);
    }

    private static void printBudget(ExecutionBudget budget) {
        System.out.printf("预算使用：模型 %d/%d 次，工具 %d/%d 次，估算 token %d/%d%n",
                budget.modelCalls(), budget.maxModelCalls(),
                budget.toolCalls(), budget.maxToolCalls(),
                budget.tokensUsed(), budget.maxTokens());
    }

    private static String envOrDefault(String key, String fallback) {
        String value = System.getenv(key);
        return (value == null || value.isBlank()) ? fallback : value;
    }
}
