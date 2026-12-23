package com.example.agent.core.multi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Supervisor 多 Agent 编排：
 * 主管按卡片路由委派；Worker 可显式交接；每次调用与交接都记录轨迹。
 * 所有失败（未知 Agent、不允许的交接、Worker 失败、循环交接、超出调用预算）都返回 FAILED 结果。
 */
public final class SupervisorAgent {

    public static final String SUPERVISOR_ID = "supervisor";

    private final SupervisorRouter router;
    private final Map<String, WorkerAgent> workers;
    private final List<AgentCard> cards;
    private final HandoffPolicy handoffPolicy;
    private final int maxSteps;

    public SupervisorAgent(SupervisorRouter router, Map<String, WorkerAgent> workers,
                           HandoffPolicy handoffPolicy, int maxSteps) {
        if (maxSteps < 1) {
            throw new IllegalArgumentException("maxSteps 必须 >= 1");
        }
        this.router = Objects.requireNonNull(router, "router");
        this.handoffPolicy = Objects.requireNonNull(handoffPolicy, "handoffPolicy");
        if (workers == null || workers.isEmpty()) {
            throw new IllegalArgumentException("至少需要 1 个 WorkerAgent");
        }
        Map<String, WorkerAgent> workerCopy = new LinkedHashMap<>();
        List<AgentCard> cardList = new ArrayList<>();
        for (Map.Entry<String, WorkerAgent> entry : workers.entrySet()) {
            String key = entry.getKey();
            WorkerAgent worker = entry.getValue();
            if (key == null || key.isBlank()) {
                throw new IllegalArgumentException("Worker 注册 key 不能为空");
            }
            if (worker == null) {
                throw new IllegalArgumentException("Worker 不能为空: " + key);
            }
            AgentCard card = worker.card();
            if (card == null) {
                throw new IllegalArgumentException("Worker 的 card 不能为空: " + key);
            }
            if (!key.equals(card.id())) {
                throw new IllegalArgumentException("Worker 注册 key 必须等于 card.id: "
                        + key + " != " + card.id());
            }
            workerCopy.put(key, worker);
            cardList.add(card);
        }
        this.workers = Collections.unmodifiableMap(workerCopy);
        this.cards = List.copyOf(cardList);
        this.maxSteps = maxSteps;
    }

    public SupervisorResult run(String taskId, String goal) {
        requireText(taskId, "taskId");
        requireText(goal, "goal");
        RunState run = new RunState(taskId);

        while (true) {
            RoutingDecision decision;
            try {
                decision = router.decide(goal, cards, List.copyOf(run.trace));
            } catch (RuntimeException e) {
                return run.fail("主管路由失败: " + messageOf(e));
            }
            if (decision == null) {
                return run.fail("主管路由返回空决策");
            }
            if (decision.action() == RoutingDecision.Action.FINAL) {
                run.add(TraceEvent.Kind.FINAL, SUPERVISOR_ID, "user", decision.finalAnswer());
                return new SupervisorResult(SupervisorResult.Status.COMPLETED,
                        decision.finalAnswer(), List.copyOf(run.trace),
                        run.workerCalls, run.handoffs, null);
            }

            String workerId = decision.workerId();
            if (!workers.containsKey(workerId)) {
                return run.fail("主管选择了未知 Agent: " + workerId);
            }
            run.add(TraceEvent.Kind.DELEGATE, SUPERVISOR_ID, workerId, decision.instruction());
            SupervisorResult failure = executeWithHandoff(run, workerId, decision.instruction());
            if (failure != null) {
                return failure;
            }
        }
    }

    /**
     * 执行一个 Worker；如果它请求交接，则继续交给目标 Worker，直到某个 Worker 完成或失败。
     * visited 检测的是同一次交接链中的重复节点；跨轮次的重复委派由 maxSteps 控制。
     */
    private SupervisorResult executeWithHandoff(RunState run, String firstWorkerId,
                                                String firstInstruction) {
        String currentId = firstWorkerId;
        AgentMessage.Type messageType = AgentMessage.Type.DELEGATE;
        String messageFrom = SUPERVISOR_ID;
        String content = firstInstruction;
        Set<String> visited = new LinkedHashSet<>();

        while (true) {
            if (run.workerCalls >= maxSteps) {
                return run.fail("超过最大 Agent 调用次数: " + maxSteps);
            }
            if (!visited.add(currentId)) {
                return run.fail("检测到 Agent 循环交接: " + currentId);
            }
            WorkerAgent worker = workers.get(currentId);
            if (worker == null) {
                return run.fail("未知 Agent: " + currentId);
            }

            int callNumber = ++run.workerCalls;
            AgentMessage message = new AgentMessage(run.taskId + "-m" + callNumber,
                    messageFrom, currentId, messageType, run.taskId, content, Map.of());
            WorkerResult result;
            try {
                result = worker.handle(message);
            } catch (RuntimeException e) {
                result = WorkerResult.failed("Worker 异常: " + messageOf(e));
            }
            if (result == null) {
                result = WorkerResult.failed("Worker 返回空结果");
            }

            if (result.status() == WorkerResult.Status.DONE) {
                run.add(TraceEvent.Kind.WORKER_DONE, currentId, SUPERVISOR_ID, result.answer());
                return null;
            }
            if (result.status() == WorkerResult.Status.FAILED) {
                run.add(TraceEvent.Kind.WORKER_FAILED, currentId, SUPERVISOR_ID, result.error());
                return run.fail("Agent " + currentId + " 失败: " + result.error());
            }

            String target = result.handoffTarget();
            if (!workers.containsKey(target)) {
                return run.fail("Agent " + currentId + " 转交到未知目标: " + target);
            }
            if (target.equals(currentId)) {
                return run.fail("Agent 不能转交给自己: " + target);
            }
            if (!handoffPolicy.allows(currentId, target)) {
                return run.fail("不允许的转交: " + currentId + " -> " + target);
            }

            String fromId = currentId;
            run.handoffs++;
            run.add(TraceEvent.Kind.HANDOFF, fromId, target, result.handoffInstruction());
            currentId = target;
            messageType = AgentMessage.Type.HANDOFF;
            messageFrom = fromId;
            content = result.handoffInstruction();
        }
    }

    private static final class RunState {
        private final String taskId;
        private final List<TraceEvent> trace = new ArrayList<>();
        private int seq;
        private int workerCalls;
        private int handoffs;

        private RunState(String taskId) {
            this.taskId = taskId;
        }

        private void add(TraceEvent.Kind kind, String from, String to, String detail) {
            trace.add(new TraceEvent(++seq, kind, from, to, taskId, detail));
        }

        private SupervisorResult fail(String error) {
            String safe = (error == null || error.isBlank()) ? "未知错误" : error;
            add(TraceEvent.Kind.ERROR, SUPERVISOR_ID, "user", safe);
            return new SupervisorResult(SupervisorResult.Status.FAILED, null,
                    List.copyOf(trace), workerCalls, handoffs, safe);
        }
    }

    private static String messageOf(RuntimeException e) {
        String message = e.getMessage();
        return (message == null || message.isBlank()) ? e.getClass().getSimpleName() : message;
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
