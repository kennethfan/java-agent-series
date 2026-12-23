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
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmRoleWorkerTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final AgentCard refundCard = new AgentCard("refund", "退款初审", "初审退款", List.of("退款"));
    private final AgentMessage message = AgentMessage.delegate(
            "m1", "supervisor", "refund", "task-1", "请初审 ORDER-1");

    @Test
    void parsesDoneHandoffAndFailed() {
        Deque<ChatResponse> script = new ArrayDeque<>(List.of(
                answer("{\"status\":\"done\",\"answer\":\"可以退款\"}"),
                answer("```json\n{\"status\":\"handoff\",\"target\":\"specialist\",\"instruction\":\"请复核 ORDER-1\"}\n```"),
                answer("{\"status\":\"failed\",\"error\":\"缺少订单号\"}")));
        List<List<Message>> requests = new ArrayList<>();
        ChatModel model = (messages, tools) -> {
            requests.add(List.copyOf(messages));
            return script.removeFirst();
        };
        LlmRoleWorker worker = new LlmRoleWorker(
                refundCard, Set.of("specialist"), "按政策初审", model, mapper);

        WorkerResult done = worker.handle(message);
        assertEquals(WorkerResult.Status.DONE, done.status());
        assertEquals("可以退款", done.answer());

        WorkerResult handoff = worker.handle(message);
        assertEquals(WorkerResult.Status.HANDOFF, handoff.status());
        assertEquals("specialist", handoff.handoffTarget());
        assertEquals("请复核 ORDER-1", handoff.handoffInstruction());

        WorkerResult failed = worker.handle(message);
        assertEquals(WorkerResult.Status.FAILED, failed.status());
        assertEquals("缺少订单号", failed.error());
        assertTrue(script.isEmpty());

        String system = requests.get(0).get(0).content();
        assertTrue(system.contains("允许转交的目标：specialist"));
        assertTrue(system.contains("按政策初审"));
        String user = requests.get(0).get(1).content();
        assertTrue(user.contains("请初审 ORDER-1"));
        assertTrue(user.contains("消息类型：DELEGATE"));
        assertTrue(user.contains("来自：supervisor"));
        assertEquals("refund", worker.card().id());
    }

    @Test
    void rejectsDisallowedTargetMalformedJsonAndModelError() {
        LlmRoleWorker disallowed = new LlmRoleWorker(refundCard, Set.of("specialist"),
                "按政策初审", answerModel(
                "{\"status\":\"handoff\",\"target\":\"other\",\"instruction\":\"x\"}"), mapper);
        WorkerResult r1 = disallowed.handle(message);
        assertEquals(WorkerResult.Status.FAILED, r1.status());
        assertTrue(r1.error().contains("未允许的转交目标"));

        LlmRoleWorker broken = new LlmRoleWorker(refundCard, Set.of(),
                "按政策初审", answerModel("随便说说"), mapper);
        WorkerResult r2 = broken.handle(message);
        assertEquals(WorkerResult.Status.FAILED, r2.status());
        assertTrue(r2.error().contains("模型输出无法解析"));

        ChatModel failing = (messages, tools) -> {
            throw new IllegalStateException("网络不可用");
        };
        LlmRoleWorker failingWorker = new LlmRoleWorker(refundCard, Set.of(),
                "按政策初审", failing, mapper);
        WorkerResult r3 = failingWorker.handle(message);
        assertEquals(WorkerResult.Status.FAILED, r3.status());
        assertTrue(r3.error().contains("网络不可用"));

        LlmRoleWorker noHandoff = new LlmRoleWorker(refundCard, Set.of(),
                "按政策初审", answerModel("{\"status\":\"done\",\"answer\":\"ok\"}"), mapper);
        assertEquals(WorkerResult.Status.DONE, noHandoff.handle(message).status());
    }

    private static ChatModel answerModel(String content) {
        return (messages, tools) -> answer(content);
    }

    private static ChatResponse answer(String content) {
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant(content, null), "stop")), null);
    }
}
