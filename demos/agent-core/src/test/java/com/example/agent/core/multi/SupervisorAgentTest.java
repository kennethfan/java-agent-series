package com.example.agent.core.multi;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SupervisorAgentTest {

    @Test
    void delegatesWorkersInOrderThenFinalizes() {
        List<AgentMessage> messages = new ArrayList<>();
        WorkerAgent order = worker("order", message -> {
            messages.add(message);
            return WorkerResult.done("订单事实");
        });
        WorkerAgent refund = worker("refund", message -> {
            messages.add(message);
            return WorkerResult.done("退款通过");
        });
        List<Integer> traceSizes = new ArrayList<>();
        SupervisorRouter router = (goal, cards, trace) -> {
            traceSizes.add(trace.size());
            return switch (traceSizes.size()) {
                case 1 -> RoutingDecision.delegate("order", "查订单");
                case 2 -> RoutingDecision.delegate("refund", "审退款");
                default -> RoutingDecision.done("最终答案：已核对并审核");
            };
        };

        SupervisorAgent supervisor = new SupervisorAgent(
                router, linkedMap(order, refund), HandoffPolicy.builder().build(), 5);
        SupervisorResult result = supervisor.run("task-1", "退款申请");

        assertTrue(result.completed());
        assertEquals("最终答案：已核对并审核", result.answer());
        assertEquals(2, result.workerCalls());
        assertEquals(0, result.handoffs());
        assertEquals(List.of(0, 2, 4), traceSizes);
        assertEquals(List.of("order", "refund"),
                messages.stream().map(AgentMessage::to).toList());
        assertTrue(messages.stream().allMatch(m -> m.type() == AgentMessage.Type.DELEGATE
                && "supervisor".equals(m.from())));
        assertEquals(List.of(TraceEvent.Kind.DELEGATE, TraceEvent.Kind.WORKER_DONE,
                        TraceEvent.Kind.DELEGATE, TraceEvent.Kind.WORKER_DONE,
                        TraceEvent.Kind.FINAL),
                result.trace().stream().map(TraceEvent::kind).toList());
    }

    @Test
    void allowsConfiguredHandoffAndPassesHandoffMessage() {
        List<AgentMessage> specialistMessages = new ArrayList<>();
        WorkerAgent refund = worker("refund",
                message -> WorkerResult.handoff("specialist", "请复核 880 元订单"));
        WorkerAgent specialist = worker("specialist", message -> {
            specialistMessages.add(message);
            return WorkerResult.done("复核通过");
        });
        SupervisorRouter router = new SupervisorRouter() {
            private int calls;

            @Override
            public RoutingDecision decide(String goal, List<AgentCard> cards,
                                          List<TraceEvent> trace) {
                calls++;
                if (calls == 1) {
                    return RoutingDecision.delegate("refund", "初审退款");
                }
                return RoutingDecision.done("最终：复核通过");
            }
        };
        HandoffPolicy policy = HandoffPolicy.builder().allow("refund", "specialist").build();

        SupervisorResult result = new SupervisorAgent(
                router, linkedMap(refund, specialist), policy, 5).run("task-2", "退款");

        assertTrue(result.completed());
        assertEquals(2, result.workerCalls());
        assertEquals(1, result.handoffs());
        assertEquals(1, specialistMessages.size());
        AgentMessage handoff = specialistMessages.get(0);
        assertEquals(AgentMessage.Type.HANDOFF, handoff.type());
        assertEquals("refund", handoff.from());
        assertEquals("specialist", handoff.to());
        assertEquals("请复核 880 元订单", handoff.content());
        assertEquals("task-2", handoff.taskId());
        assertFalse(handoff.id().isBlank());
        assertEquals(List.of(TraceEvent.Kind.DELEGATE, TraceEvent.Kind.HANDOFF,
                        TraceEvent.Kind.WORKER_DONE, TraceEvent.Kind.FINAL),
                result.trace().stream().map(TraceEvent::kind).toList());
    }

    @Test
    void rejectsDisallowedHandoff() {
        WorkerAgent refund = worker("refund",
                message -> WorkerResult.handoff("specialist", "请复核"));
        WorkerAgent specialist = worker("specialist", message -> WorkerResult.done("不应执行"));
        SupervisorRouter router = (goal, cards, trace) ->
                RoutingDecision.delegate("refund", "初审");

        SupervisorResult result = new SupervisorAgent(
                router, linkedMap(refund, specialist), HandoffPolicy.builder().build(), 5)
                .run("task-3", "退款");

        assertTrue(result.failed());
        assertEquals(1, result.workerCalls());
        assertEquals(0, result.handoffs());
        assertTrue(result.error().contains("不允许的转交: refund -> specialist"));
        assertEquals(TraceEvent.Kind.ERROR,
                result.trace().get(result.trace().size() - 1).kind());
        assertNull(result.answer());
    }

    @Test
    void propagatesWorkerFailureWithoutFinalizing() {
        AtomicInteger routerCalls = new AtomicInteger();
        WorkerAgent order = worker("order", message -> WorkerResult.failed("数据库不可用"));
        SupervisorRouter router = (goal, cards, trace) -> {
            routerCalls.incrementAndGet();
            return RoutingDecision.delegate("order", "查订单");
        };

        SupervisorResult result = new SupervisorAgent(
                router, linkedMap(order), HandoffPolicy.builder().build(), 5)
                .run("task-4", "查订单");

        assertTrue(result.failed());
        assertEquals(1, routerCalls.get());
        assertEquals(1, result.workerCalls());
        assertTrue(result.error().contains("Agent order 失败: 数据库不可用"));
        assertEquals(List.of(TraceEvent.Kind.DELEGATE, TraceEvent.Kind.WORKER_FAILED,
                        TraceEvent.Kind.ERROR),
                result.trace().stream().map(TraceEvent::kind).toList());
        assertNull(result.answer());
    }

    @Test
    void detectsHandoffCycle() {
        WorkerAgent a = worker("a", message -> WorkerResult.handoff("b", "给 b"));
        WorkerAgent b = worker("b", message -> WorkerResult.handoff("a", "回给 a"));
        HandoffPolicy policy = HandoffPolicy.builder().allow("a", "b").allow("b", "a").build();
        SupervisorRouter router = (goal, cards, trace) ->
                RoutingDecision.delegate("a", "开始");

        SupervisorResult result = new SupervisorAgent(
                router, linkedMap(a, b), policy, 10).run("task-5", "循环");

        assertTrue(result.failed());
        assertTrue(result.error().contains("检测到 Agent 循环交接: a"));
        assertEquals(2, result.workerCalls());
        assertEquals(2, result.handoffs());
        assertEquals(List.of(TraceEvent.Kind.DELEGATE, TraceEvent.Kind.HANDOFF,
                        TraceEvent.Kind.HANDOFF, TraceEvent.Kind.ERROR),
                result.trace().stream().map(TraceEvent::kind).toList());
    }

    @Test
    void failsWhenRouterChoosesUnknownWorker() {
        WorkerAgent order = worker("order", message -> WorkerResult.done("ok"));
        SupervisorRouter router = (goal, cards, trace) ->
                RoutingDecision.delegate("missing", "x");

        SupervisorResult result = new SupervisorAgent(
                router, linkedMap(order), HandoffPolicy.builder().build(), 5)
                .run("task-6", "x");

        assertTrue(result.failed());
        assertTrue(result.error().contains("未知 Agent: missing"));
        assertEquals(0, result.workerCalls());
        assertEquals(List.of(TraceEvent.Kind.ERROR),
                result.trace().stream().map(TraceEvent::kind).toList());
    }

    @Test
    void enforcesMaxAgentCalls() {
        AtomicInteger routerCalls = new AtomicInteger();
        WorkerAgent order = worker("order", message -> WorkerResult.done("完成"));
        SupervisorRouter router = (goal, cards, trace) -> {
            routerCalls.incrementAndGet();
            return RoutingDecision.delegate("order", "继续");
        };

        SupervisorResult result = new SupervisorAgent(
                router, linkedMap(order), HandoffPolicy.builder().build(), 2)
                .run("task-7", "预算");

        assertTrue(result.failed());
        assertTrue(result.error().contains("超过最大 Agent 调用次数: 2"));
        assertEquals(2, result.workerCalls());
        assertEquals(3, routerCalls.get());
        assertEquals(List.of(TraceEvent.Kind.DELEGATE, TraceEvent.Kind.WORKER_DONE,
                        TraceEvent.Kind.DELEGATE, TraceEvent.Kind.WORKER_DONE,
                        TraceEvent.Kind.DELEGATE, TraceEvent.Kind.ERROR),
                result.trace().stream().map(TraceEvent::kind).toList());
    }

    private static WorkerAgent worker(String id,
                                      java.util.function.Function<AgentMessage, WorkerResult> handler) {
        return new WorkerAgent() {
            @Override
            public AgentCard card() {
                return new AgentCard(id, id, "测试 Worker " + id, List.of("测试"));
            }

            @Override
            public WorkerResult handle(AgentMessage message) {
                return handler.apply(message);
            }
        };
    }

    private static Map<String, WorkerAgent> linkedMap(WorkerAgent... workers) {
        Map<String, WorkerAgent> map = new LinkedHashMap<>();
        for (WorkerAgent worker : workers) {
            map.put(worker.card().id(), worker);
        }
        return map;
    }
}
