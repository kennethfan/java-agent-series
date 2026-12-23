package com.example.agent.a07;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.multi.HandoffPolicy;
import com.example.agent.core.multi.LlmSupervisorRouter;
import com.example.agent.core.multi.SupervisorAgent;
import com.example.agent.core.multi.SupervisorResult;
import com.example.agent.core.multi.TraceEvent;
import com.example.agent.core.multi.WorkerAgent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SupportTeamTest {

    @Test
    void supervisorDelegatesHandsOffAndFinalizesWithTrace() {
        Deque<ChatResponse> script = new ArrayDeque<>(List.of(
                answer("{\"action\":\"delegate\",\"worker\":\"order\",\"instruction\":\"核对订单 ORD-1001 事实。\"}"),
                answer("{\"status\":\"done\",\"answer\":\"订单 ORD-1001：880 元，支付后 3 天，已发货，有凭证。\"}"),
                answer("{\"action\":\"delegate\",\"worker\":\"refund\",\"instruction\":\"按政策初审订单 ORD-1001：880 元、支付后 3 天、已发货、有凭证。\"}"),
                answer("{\"status\":\"handoff\",\"target\":\"refund_specialist\",\"instruction\":\"ORD-1001 金额 880 元且已发货，请复核。\"}"),
                answer("{\"status\":\"done\",\"answer\":\"已发货订单不能直接退款，需在收货后按退货流程办理。\"}"),
                answer("{\"action\":\"final\",\"answer\":\"订单 ORD-1001 金额 880 元、已发货且有凭证；已发货订单需在收货后按退货流程办理退款。\"}")));
        List<List<Message>> requests = new ArrayList<>();
        ChatModel model = (messages, tools) -> {
            requests.add(List.copyOf(messages));
            return script.removeFirst();
        };

        Map<String, WorkerAgent> team = SupportTeam.build(model);
        HandoffPolicy policy = HandoffPolicy.builder()
                .allow(SupportTeam.REFUND, SupportTeam.REFUND_SPECIALIST)
                .build();
        SupervisorAgent supervisor = new SupervisorAgent(
                new LlmSupervisorRouter(model, new ObjectMapper()), team, policy, 8);
        SupervisorResult result = supervisor.run("task-1", "订单 ORD-1001 申请退款 880 元，已发货且有凭证。");

        assertTrue(result.completed());
        assertEquals(3, result.workerCalls());
        assertEquals(1, result.handoffs());
        assertEquals(6, requests.size());
        assertTrue(script.isEmpty());
        assertTrue(result.answer().contains("退货流程"));
        assertEquals(List.of(TraceEvent.Kind.DELEGATE, TraceEvent.Kind.WORKER_DONE,
                        TraceEvent.Kind.DELEGATE, TraceEvent.Kind.HANDOFF,
                        TraceEvent.Kind.WORKER_DONE, TraceEvent.Kind.FINAL),
                result.trace().stream().map(TraceEvent::kind).toList());

        String refundPrompt = requests.get(3).get(0).content();
        assertTrue(refundPrompt.contains("refund_specialist"));
        String specialistUserPrompt = requests.get(4).get(1).content();
        assertTrue(specialistUserPrompt.contains("消息类型：HANDOFF"));
        assertTrue(specialistUserPrompt.contains("来自：refund"));
        assertTrue(specialistUserPrompt.contains("ORD-1001"));
    }

    private static ChatResponse answer(String content) {
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant(content, null), "stop")), null);
    }
}
