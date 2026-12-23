package com.example.agent.core.workflow;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowEngineTest {

    @Test
    void routesByStateAndSavesCompletedCheckpoint() {
        WorkflowGraph graph = WorkflowGraph.builder()
                .start("start")
                .node("start", state -> {
                    state.put("route", "left");
                    return NodeResult.continueNext();
                })
                .node("left", state -> {
                    state.put("result", "L");
                    return NodeResult.finish();
                })
                .node("right", state -> {
                    state.put("result", "R");
                    return NodeResult.finish();
                })
                .edge("start", state -> "left".equals(state.getString("route")) ? "left" : "right")
                .build();

        InMemoryCheckpointStore store = new InMemoryCheckpointStore();
        WorkflowEngine engine = new WorkflowEngine(graph, store, 10);
        WorkflowRun run = engine.start("run-1", Map.of("input", 1));

        assertTrue(run.completed());
        assertEquals("L", run.state().get("result"));
        assertEquals(2, run.steps());
        Checkpoint checkpoint = store.load("run-1").orElseThrow();
        assertEquals(WorkflowStatus.COMPLETED, checkpoint.status());
        assertNull(checkpoint.node());
        assertEquals("L", checkpoint.state().get("result"));
    }

    @Test
    void pausesForHumanApprovalAndResumesWithDecision() {
        WorkflowGraph graph = WorkflowGraph.builder()
                .start("approval")
                .node("approval", new HumanApprovalNode("请确认"))
                .node("approved", state -> {
                    state.put("result", "ok");
                    return NodeResult.finish();
                })
                .node("rejected", state -> {
                    state.put("result", "no");
                    return NodeResult.finish();
                })
                .edge("approval", state -> "APPROVED".equals(state.getString("approvalDecision"))
                        ? "approved" : "rejected")
                .build();

        InMemoryCheckpointStore store = new InMemoryCheckpointStore();
        WorkflowEngine engine = new WorkflowEngine(graph, store, 10);
        WorkflowRun waiting = engine.start("run-2", Map.of("orderId", "O1"));

        assertEquals(WorkflowStatus.WAITING_INPUT, waiting.status());
        assertEquals("请确认", waiting.prompt());
        assertEquals(1, waiting.steps());
        Checkpoint waitingCheckpoint = store.load("run-2").orElseThrow();
        assertEquals("approval", waitingCheckpoint.node());
        assertEquals(WorkflowStatus.WAITING_INPUT, waitingCheckpoint.status());

        WorkflowRun done = engine.resume("run-2", Map.of("approved", false));
        assertTrue(done.completed());
        assertEquals("no", done.state().get("result"));
        assertEquals("REJECTED", done.state().get("approvalDecision"));
        assertEquals("O1", done.state().get("orderId"));
        assertEquals(3, done.steps());
        assertThrows(IllegalStateException.class,
                () -> engine.resume("run-2", Map.of("approved", true)));
    }

    @Test
    void resumesFromRunningCheckpointAfterCrash() {
        WorkflowGraph graph = WorkflowGraph.builder()
                .start("a")
                .node("a", state -> {
                    state.put("executedA", true);
                    return NodeResult.continueNext();
                })
                .node("b", state -> {
                    state.put("executedB", true);
                    return NodeResult.finish();
                })
                .edge("a", "b")
                .build();

        InMemoryCheckpointStore store = new InMemoryCheckpointStore();
        // 模拟进程在节点 a 完成后、节点 b 执行前崩溃留下的断点
        store.save(new Checkpoint("run-crash", WorkflowStatus.RUNNING, "b",
                Map.of("executedA", true), null, 1, null));

        WorkflowRun resumed = new WorkflowEngine(graph, store, 10).resume("run-crash", Map.of());
        assertTrue(resumed.completed());
        assertEquals(Boolean.TRUE, resumed.state().get("executedA"));
        assertEquals(Boolean.TRUE, resumed.state().get("executedB"));
        assertEquals(2, resumed.steps());
    }

    @Test
    void failsWhenMaxStepsExceeded() {
        WorkflowGraph graph = WorkflowGraph.builder()
                .start("loop")
                .node("loop", state -> {
                    Integer count = state.getInt("count");
                    state.put("count", count == null ? 1 : count + 1);
                    return NodeResult.continueNext();
                })
                .edge("loop", "loop")
                .build();

        InMemoryCheckpointStore store = new InMemoryCheckpointStore();
        WorkflowEngine engine = new WorkflowEngine(graph, store, 3);
        WorkflowRun run = engine.start("run-3", Map.of());

        assertTrue(run.failed());
        assertEquals(3, run.steps());
        assertTrue(run.error().contains("最大步数"));
        assertEquals(WorkflowStatus.FAILED, store.load("run-3").orElseThrow().status());
    }

    @Test
    void rejectsDuplicateRunIdAndConvertsNodeExceptionToFailedResult() {
        WorkflowGraph graph = WorkflowGraph.builder()
                .start("boom")
                .node("boom", state -> {
                    throw new IllegalStateException("模拟失败");
                })
                .build();

        InMemoryCheckpointStore store = new InMemoryCheckpointStore();
        WorkflowEngine engine = new WorkflowEngine(graph, store, 5);
        WorkflowRun failed = engine.start("run-4", Map.of());

        assertTrue(failed.failed());
        assertTrue(failed.error().contains("模拟失败"));
        assertThrows(IllegalStateException.class, () -> engine.start("run-4", Map.of()));
    }
}
