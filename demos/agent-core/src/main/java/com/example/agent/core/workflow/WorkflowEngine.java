package com.example.agent.core.workflow;

import java.util.Map;
import java.util.Objects;

/**
 * 工作流引擎：沿显式图执行节点，每个节点后写入断点；支持人工暂停与从断点恢复。
 *
 * <p>返回 WAITING_INPUT 时，checkpoint.node 是暂停的节点；resume 会把人工输入合并进 state，
 * 并重新执行该节点。返回 RUNNING 的断点用于进程中断后的续跑：从 checkpoint.node 开始继续执行。</p>
 */
public final class WorkflowEngine {

    private final WorkflowGraph graph;
    private final CheckpointStore store;
    private final int maxSteps;

    public WorkflowEngine(WorkflowGraph graph, CheckpointStore store, int maxSteps) {
        if (maxSteps < 1) {
            throw new IllegalArgumentException("maxSteps 必须 >= 1");
        }
        this.graph = Objects.requireNonNull(graph, "graph");
        this.store = Objects.requireNonNull(store, "store");
        this.maxSteps = maxSteps;
    }

    public WorkflowRun start(String runId, Map<String, Object> input) {
        if (runId == null || runId.isBlank()) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        if (store.load(runId).isPresent()) {
            throw new IllegalStateException("runId 已存在: " + runId);
        }
        return execute(runId, new WorkflowState(input), graph.startNode(), 0);
    }

    public WorkflowRun resume(String runId, Map<String, Object> input) {
        if (runId == null || runId.isBlank()) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        Checkpoint checkpoint = store.load(runId)
                .orElseThrow(() -> new IllegalStateException("找不到断点: " + runId));
        if (checkpoint.status() == WorkflowStatus.COMPLETED
                || checkpoint.status() == WorkflowStatus.FAILED) {
            throw new IllegalStateException("任务已结束，无法恢复: " + checkpoint.status());
        }
        WorkflowState state = new WorkflowState(checkpoint.state());
        if (input != null) {
            input.forEach(state::put);
        }
        // WAITING_INPUT: 重跑暂停节点；RUNNING: checkpoint.node 是下一个待执行节点
        return execute(runId, state, checkpoint.node(), checkpoint.steps());
    }

    private WorkflowRun execute(String runId, WorkflowState state, String firstNode, int initialSteps) {
        String current = firstNode;
        int steps = initialSteps;
        while (true) {
            if (steps >= maxSteps) {
                return fail(runId, state, current, steps, "超过最大步数: " + maxSteps);
            }
            NodeResult result;
            try {
                result = graph.node(current).execute(state);
            } catch (RuntimeException e) {
                return fail(runId, state, current, steps,
                        "节点执行失败(" + current + "): " + e.getMessage());
            }
            steps++;

            if (result.type() == NodeResult.Type.PAUSE) {
                Checkpoint checkpoint = new Checkpoint(runId, WorkflowStatus.WAITING_INPUT,
                        current, state.snapshot(), result.prompt(), steps, null);
                store.save(checkpoint);
                return new WorkflowRun(runId, WorkflowStatus.WAITING_INPUT,
                        checkpoint.state(), result.prompt(), steps, null);
            }
            if (result.type() == NodeResult.Type.FINISH) {
                return complete(runId, state, steps);
            }

            String next;
            try {
                next = graph.next(current, state);
            } catch (RuntimeException e) {
                return fail(runId, state, current, steps, e.getMessage());
            }
            if (WorkflowGraph.END.equals(next)) {
                return complete(runId, state, steps);
            }
            if (!graph.hasNode(next)) {
                return fail(runId, state, next, steps, "未知路由节点: " + next);
            }

            store.save(new Checkpoint(runId, WorkflowStatus.RUNNING, next,
                    state.snapshot(), null, steps, null));
            current = next;
        }
    }

    private WorkflowRun complete(String runId, WorkflowState state, int steps) {
        Checkpoint checkpoint = new Checkpoint(runId, WorkflowStatus.COMPLETED, null,
                state.snapshot(), null, steps, null);
        store.save(checkpoint);
        return new WorkflowRun(runId, WorkflowStatus.COMPLETED,
                checkpoint.state(), null, steps, null);
    }

    private WorkflowRun fail(String runId, WorkflowState state, String node, int steps,
                             String error) {
        Checkpoint checkpoint = new Checkpoint(runId, WorkflowStatus.FAILED, node,
                state.snapshot(), null, steps, error);
        store.save(checkpoint);
        return new WorkflowRun(runId, WorkflowStatus.FAILED,
                checkpoint.state(), null, steps, error);
    }
}
