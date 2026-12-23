package com.example.agent.core.multi;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmSupervisorRouterTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final List<AgentCard> cards = List.of(
            new AgentCard("refund", "退款初审", "初审退款", List.of("退款")),
            new AgentCard("specialist", "复核专员", "复核退款", List.of("复核")));

    @Test
    void parsesDelegateAndFinalFromFencedJsonAndSendsCardsAndTrace() {
        Deque<ChatResponse> script = new ArrayDeque<>(List.of(
                answer("```json\n{\"action\":\"delegate\",\"worker\":\"refund\",\"instruction\":\"初审 ORD-1\"}\n```"),
                answer("{\"action\":\"final\",\"answer\":\"已完成\"}")));
        List<List<Message>> requests = new ArrayList<>();
        ChatModel model = (messages, tools) -> {
            requests.add(List.copyOf(messages));
            return script.removeFirst();
        };
        LlmSupervisorRouter router = new LlmSupervisorRouter(model, mapper);

        RoutingDecision first = router.decide("退款目标", cards,
                List.of(new TraceEvent(1, TraceEvent.Kind.DELEGATE,
                        "supervisor", "refund", "task-1", "查订单")));
        assertEquals(RoutingDecision.Action.DELEGATE, first.action());
        assertEquals("refund", first.workerId());
        assertEquals("初审 ORD-1", first.instruction());
        String prompt = requests.get(0).get(1).content();
        assertTrue(prompt.contains("退款目标"));
        assertTrue(prompt.contains("id=refund"));
        assertTrue(prompt.contains("复核"));
        assertTrue(prompt.contains("查订单"));

        RoutingDecision second = router.decide("退款目标", cards, List.of());
        assertEquals(RoutingDecision.Action.FINAL, second.action());
        assertEquals("已完成", second.finalAnswer());
        assertTrue(script.isEmpty());
    }

    @Test
    void rejectsInvalidActionOrMissingFields() {
        assertThrows(IllegalArgumentException.class, () -> new LlmSupervisorRouter(
                answerModel("{\"action\":\"unknown\"}"), mapper).decide("目标", cards, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new LlmSupervisorRouter(
                answerModel("{\"action\":\"delegate\",\"worker\":\"refund\"}"), mapper)
                .decide("目标", cards, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new LlmSupervisorRouter(
                answerModel("不是 JSON"), mapper).decide("目标", cards, List.of()));
    }

    private static ChatModel answerModel(String content) {
        return (messages, tools) -> answer(content);
    }

    private static ChatResponse answer(String content) {
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant(content, null), "stop")), null);
    }
}
