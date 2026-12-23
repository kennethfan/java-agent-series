package com.example.agent.a06;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.workflow.CheckpointStore;
import com.example.agent.core.workflow.InMemoryCheckpointStore;
import com.example.agent.core.workflow.JsonFileCheckpointStore;
import com.example.agent.core.workflow.WorkflowEngine;
import com.example.agent.core.workflow.WorkflowGraph;
import com.example.agent.core.workflow.WorkflowRun;
import com.example.agent.core.workflow.WorkflowStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RefundWorkflowTest {

    @Test
    void lowValueUnshippedIsAutoApprovedWithoutModel() {
        AtomicInteger modelCalls = new AtomicInteger();
        ChatModel model = (messages, tools) -> {
            modelCalls.incrementAndGet();
            return answer("不应调用模型");
        };
        InMemoryCheckpointStore store = new InMemoryCheckpointStore();
        WorkflowRun run = engine(model, store).start("low-1",
                input("ORD-1", 128, 2, false, false));

        assertTrue(run.completed());
        assertEquals("APPROVED", run.state().get(RefundWorkflow.KEY_DECISION));
        assertTrue(run.state().get(RefundWorkflow.KEY_REASON).toString().contains("自动通过"));
        assertEquals(3, run.steps());
        assertEquals(0, modelCalls.get());
    }

    @Test
    void invalidInputIsRejectedByValidation() {
        AtomicInteger modelCalls = new AtomicInteger();
        ChatModel model = (messages, tools) -> {
            modelCalls.incrementAndGet();
            return answer("不应调用模型");
        };
        InMemoryCheckpointStore store = new InMemoryCheckpointStore();
        WorkflowRun run = engine(model, store).start("invalid-1",
                input("", 128, 2, false, false));

        assertTrue(run.completed());
        assertEquals("REJECTED", run.state().get(RefundWorkflow.KEY_DECISION));
        assertTrue(run.state().get(RefundWorkflow.KEY_REASON).toString().contains("非法"));
        assertEquals(2, run.steps());
        assertEquals(0, modelCalls.get());
    }

    @Test
    void shippedWithoutEvidenceIsRejectedByRule() {
        AtomicInteger modelCalls = new AtomicInteger();
        ChatModel model = (messages, tools) -> {
            modelCalls.incrementAndGet();
            return answer("不应调用模型");
        };
        InMemoryCheckpointStore store = new InMemoryCheckpointStore();
        WorkflowRun run = engine(model, store).start("rule-reject-1",
                input("ORD-2", 560, 2, true, false));

        assertTrue(run.completed());
        assertEquals("REJECTED", run.state().get(RefundWorkflow.KEY_DECISION));
        assertTrue(run.state().get(RefundWorkflow.KEY_REASON).toString().contains("未提供凭证"));
        assertEquals(3, run.steps());
        assertEquals(0, modelCalls.get());
    }

    @Test
    void highValuePausesForAiAndHumanApprovalThenResumesApproved() {
        AtomicInteger modelCalls = new AtomicInteger();
        ChatModel model = (messages, tools) -> {
            modelCalls.incrementAndGet();
            return answer("已发货 3 天且有凭证，风险较低。");
        };
        InMemoryCheckpointStore store = new InMemoryCheckpointStore();
        WorkflowEngine engine = engine(model, store);
        String runId = "high-1";

        WorkflowRun waiting = engine.start(runId,
                input("ORD-HIGH-1", 880, 3, true, true));
        assertTrue(waiting.waitingInput());
        assertEquals(WorkflowStatus.WAITING_INPUT, waiting.status());
        assertEquals(4, waiting.steps());
        assertTrue(waiting.prompt().contains("ORD-HIGH-1"));
        assertTrue(waiting.prompt().contains("880"));
        assertTrue(waiting.prompt().contains("风险较低"));
        assertEquals("已发货 3 天且有凭证，风险较低。",
                waiting.state().get(RefundWorkflow.KEY_AI_SUMMARY));
        assertEquals("humanApproval", store.load(runId).orElseThrow().node());
        assertEquals(1, modelCalls.get());

        WorkflowRun completed = engine.resume(runId, Map.of("approved", true));
        assertTrue(completed.completed());
        assertEquals("APPROVED", completed.state().get(RefundWorkflow.KEY_DECISION));
        assertEquals("APPROVED", completed.state().get(RefundWorkflow.KEY_APPROVAL_DECISION));
        assertTrue(completed.state().get(RefundWorkflow.KEY_REASON).toString().contains("人工审批通过"));
        assertEquals(6, completed.steps());
        assertEquals(1, modelCalls.get());
    }

    @Test
    void humanRejectionEndsAsRejected() {
        ChatModel model = (messages, tools) -> answer("需人工确认。");
        InMemoryCheckpointStore store = new InMemoryCheckpointStore();
        WorkflowEngine engine = engine(model, store);
        String runId = "high-reject-1";

        WorkflowRun waiting = engine.start(runId, input("ORD-HIGH-2", 880, 3, true, true));
        assertTrue(waiting.waitingInput());

        WorkflowRun completed = engine.resume(runId, Map.of("approved", false));
        assertTrue(completed.completed());
        assertEquals("REJECTED", completed.state().get(RefundWorkflow.KEY_DECISION));
        assertEquals("REJECTED", completed.state().get(RefundWorkflow.KEY_APPROVAL_DECISION));
        assertEquals("人工审批拒绝", completed.state().get(RefundWorkflow.KEY_REASON));
        assertEquals(6, completed.steps());
    }

    @Test
    void fileCheckpointSurvivesEngineRestart(@TempDir Path tempDir) {
        AtomicInteger modelCalls = new AtomicInteger();
        ChatModel model = (messages, tools) -> {
            if (modelCalls.incrementAndGet() > 1) {
                throw new AssertionError("恢复后不应再次调用模型");
            }
            return answer("远程订单，有凭证，建议人工确认。");
        };
        WorkflowGraph graph = RefundWorkflow.build(model);
        String runId = "persist-1";
        CheckpointStore store1 = new JsonFileCheckpointStore(tempDir);
        WorkflowRun waiting = new WorkflowEngine(graph, store1, 20)
                .start(runId, input("ORD-PERSIST", 880, 3, true, true));
        assertTrue(waiting.waitingInput());

        CheckpointStore store2 = new JsonFileCheckpointStore(tempDir);
        WorkflowRun completed = new WorkflowEngine(graph, store2, 20)
                .resume(runId, Map.of("approved", true));
        assertTrue(completed.completed());
        assertEquals("APPROVED", completed.state().get(RefundWorkflow.KEY_DECISION));
        assertEquals(6, completed.steps());
        assertEquals(1, modelCalls.get());
        assertFalse(store2.load(runId).orElseThrow().status() == WorkflowStatus.WAITING_INPUT);
    }

    private static WorkflowEngine engine(ChatModel model, CheckpointStore store) {
        return new WorkflowEngine(RefundWorkflow.build(model), store, 20);
    }

    private static Map<String, Object> input(String orderId, int amount, int days,
                                             boolean shipped, boolean evidence) {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put(RefundWorkflow.KEY_ORDER_ID, orderId);
        input.put(RefundWorkflow.KEY_AMOUNT_YUAN, amount);
        input.put(RefundWorkflow.KEY_DAYS_SINCE_PAYMENT, days);
        input.put(RefundWorkflow.KEY_SHIPPED, shipped);
        input.put(RefundWorkflow.KEY_EVIDENCE_PROVIDED, evidence);
        return input;
    }

    private static ChatResponse answer(String content) {
        return new ChatResponse("resp",
                java.util.List.of(new ChatResponse.Choice(0, Message.assistant(content, null), "stop")), null);
    }
}
