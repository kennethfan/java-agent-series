package com.example.agent.a05;

import com.example.agent.core.context.HeuristicTokenEstimator;
import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import com.example.agent.core.plan.ExecutionBudget;
import com.example.agent.core.plan.LlmReflector;
import com.example.agent.core.plan.Plan;
import com.example.agent.core.plan.PlanExecuteAgent;
import com.example.agent.core.plan.PlanStep;
import com.example.agent.core.plan.Planner;
import com.example.agent.core.plan.ReflectiveAnswerer;
import com.example.agent.core.tool.AnnotatedTool;
import com.example.agent.core.tool.AnnotatedToolFactory;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanReflectTest {

    @Test
    void plansExecutesToolsSynthesizesAndPassesReflection() {
        Deque<ChatResponse> script = new ArrayDeque<>(List.of(
                toolCallResponse("call_1", "lookup_attractions", "{\"city\":\"杭州\"}"),
                answerResponse("杭州推荐景点：西湖、灵隐寺。"),
                toolCallResponse("call_2", "estimate_cost", "{\"city\":\"杭州\",\"days\":3}"),
                answerResponse("杭州三天预算约 1800 元，在 2000 元内。"),
                answerResponse("推荐西湖、灵隐寺；杭州三天预算约 1800 元，控制在 2000 元内。"),
                answerResponse("{\"passed\":true,\"issues\":[]}")));
        ChatModel model = (messages, tools) -> script.removeFirst();

        ObjectMapper mapper = new ObjectMapper();
        ToolRegistry registry = new ToolRegistry(mapper);
        for (AnnotatedTool tool : AnnotatedToolFactory.from(new TravelTools(), mapper)) {
            registry.register(tool);
        }

        Planner planner = goal -> new Plan(goal, List.of(
                new PlanStep(1, "查询杭州景点建议"),
                new PlanStep(2, "估算杭州三天预算")));
        ExecutionBudget budget = new ExecutionBudget(20, 20, 20000, new HeuristicTokenEstimator());
        PlanExecuteAgent planAgent = new PlanExecuteAgent(planner, model, registry, budget, 3);

        String goal = "规划杭州三天行程";
        PlanExecuteAgent.RunResult run = planAgent.run(goal);

        assertTrue(run.completed());
        assertEquals(2, run.outcomes().size());
        assertTrue(run.outcomes().stream().allMatch(o -> o.result().succeeded()));
        assertEquals("推荐西湖、灵隐寺；杭州三天预算约 1800 元，控制在 2000 元内。",
                run.finalAnswer());
        assertTrue(run.outcomes().get(0).result().transcript().stream()
                .anyMatch(m -> "tool".equals(m.role()) && m.content().contains("西湖")));

        List<String> evidence = run.outcomes().stream()
                .map(o -> o.step().objective() + " => " + o.result().answer())
                .toList();
        ReflectiveAnswerer answerer = new ReflectiveAnswerer(
                model, new LlmReflector(model, mapper, budget), 1, budget);
        ReflectiveAnswerer.Result finalResult =
                answerer.answer(goal, run.finalAnswer(), evidence);

        assertEquals(run.finalAnswer(), finalResult.answer());
        assertEquals(1, finalResult.rounds());
        assertTrue(finalResult.finalReflection().passed());
        assertTrue(script.isEmpty());
        assertEquals(6, budget.modelCalls());
        assertEquals(2, budget.toolCalls());
    }

    private static ChatResponse toolCallResponse(String id, String name, String args) {
        ToolCall call = new ToolCall(id, "function", new ToolCall.Function(name, args));
        Message assistant = Message.assistant(null, List.of(call));
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, assistant, "tool_calls")), null);
    }

    private static ChatResponse answerResponse(String content) {
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant(content, null), "stop")), null);
    }
}
