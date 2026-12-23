package com.example.agent.core.reliability;

import com.example.agent.core.llm.ModelCallException;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CostTrackerTest {

    @Test
    void computesCostWithBigDecimalAndTracksActualAndUnbilledRequests() {
        CostTracker tracker = new CostTracker();
        tracker.register(new ModelPricing("deepseek-chat",
                new BigDecimal("0.27"), new BigDecimal("1.10")));
        CostTrackingChatModel model = new CostTrackingChatModel((messages, tools) ->
                new ChatResponse("resp",
                        List.of(new ChatResponse.Choice(0,
                                Message.assistant("ok", null), "stop")),
                        new ChatResponse.Usage(1000, 500, 1500)),
                "deepseek-chat", tracker);

        model.chat(List.of(Message.user("hi")), List.of());
        model.chat(List.of(Message.user("hi")), List.of());

        CostTracker.Snapshot snapshot = tracker.snapshot();
        assertEquals(2, snapshot.requests());
        assertEquals(0, snapshot.unbilledRequests());
        assertEquals(2000, snapshot.inputTokens());
        assertEquals(1000, snapshot.outputTokens());
        assertEquals(new BigDecimal("0.00164000"), snapshot.totalCostUsd());

        CostTrackingChatModel noUsage = new CostTrackingChatModel((messages, tools) ->
                new ChatResponse("resp",
                        List.of(new ChatResponse.Choice(0,
                                Message.assistant("ok", null), "stop")), null),
                "deepseek-chat", tracker);
        noUsage.chat(List.of(Message.user("hi")), List.of());
        assertEquals(1, tracker.snapshot().unbilledRequests());
        assertEquals(3, tracker.snapshot().requests());
    }

    @Test
    void rejectsUnregisteredModelAndNegativeUsage() {
        CostTracker tracker = new CostTracker();
        assertThrows(IllegalArgumentException.class,
                () -> tracker.record("unknown", 10, 10));

        tracker.register(new ModelPricing("m", new BigDecimal("1"), new BigDecimal("2")));
        assertThrows(IllegalArgumentException.class,
                () -> tracker.record("m", -1, 2));

        ModelPricing pricing = new ModelPricing("demo", new BigDecimal("3"), new BigDecimal("6"));
        assertEquals(new BigDecimal("0.00000900"), pricing.costUsd(1, 1));

        CostTrackingChatModel negativeUsage = new CostTrackingChatModel((messages, tools) ->
                new ChatResponse("resp",
                        List.of(new ChatResponse.Choice(0,
                                Message.assistant("ok", null), "stop")),
                        new ChatResponse.Usage(-5, 1, 1)),
                "m", tracker);
        ModelCallException ex = assertThrows(ModelCallException.class,
                () -> negativeUsage.chat(List.of(Message.user("hi")), List.of()));
        assertEquals(ModelCallException.Kind.INVALID_RESPONSE, ex.kind());
    }
}
