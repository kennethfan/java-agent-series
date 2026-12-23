package com.example.agent.a08;

import com.example.agent.core.context.HeuristicTokenEstimator;
import com.example.agent.core.eval.EvalCase;
import com.example.agent.core.eval.EvalHarness;
import com.example.agent.core.eval.EvalReport;
import com.example.agent.core.eval.EvalResult;
import com.example.agent.core.eval.RuleEvaluator;
import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import com.example.agent.core.obs.TraceSpan;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SupportEvalTest {

    @Test
    void scriptedAgentProducesTraceMetricsAndPassesRules() {
        Deque<ChatResponse> script = new ArrayDeque<>(List.of(
                toolCall("c1", "lookup_order", "{\"orderId\":\"ORD-1001\"}"),
                toolCall("c2", "refund_policy", "{}"),
                answer(EvalCases.SHIPPED_ANSWER)));
        ChatModel model = (messages, tools) -> script.removeFirst();

        SupportEvalTarget target = new SupportEvalTarget(
                model, "fake", "scripted", new HeuristicTokenEstimator());
        EvalCase evalCase = EvalCases.load().stream()
                .filter(item -> item.id().equals("refund-shipped"))
                .findFirst().orElseThrow();

        EvalReport report = new EvalHarness(target, new RuleEvaluator()).run(List.of(evalCase));

        assertTrue(report.results().get(0).passed(),
                () -> report.results().get(0).ruleChecks().toString());
        EvalResult result = report.results().get(0);
        assertNotNull(result.output());
        assertEquals(List.of("lookup_order", "refund_policy"), result.output().toolSequence());
        assertEquals(5, result.output().spans().size());
        assertEquals(3, result.metrics().modelCalls());
        assertEquals(2, result.metrics().toolCalls());
        assertEquals(30, result.metrics().inputTokens());
        assertEquals(15, result.metrics().outputTokens());
        assertEquals(45, result.metrics().totalTokens());
        assertEquals(0, result.metrics().errorCount());
        assertTrue(result.output().spans().stream()
                .anyMatch(span -> span.kind() == TraceSpan.Kind.CHAT
                        && span.name().equals("chat scripted")));
        assertTrue(script.isEmpty());
    }

    private static ChatResponse toolCall(String id, String name, String args) {
        ToolCall call = new ToolCall(id, "function", new ToolCall.Function(name, args));
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant(null, List.of(call)), "tool_calls")),
                new ChatResponse.Usage(10, 5, 15));
    }

    private static ChatResponse answer(String content) {
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant(content, null), "stop")),
                new ChatResponse.Usage(10, 5, 15));
    }
}
