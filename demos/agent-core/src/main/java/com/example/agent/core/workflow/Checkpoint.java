package com.example.agent.core.workflow;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 持久化断点：记录运行状态、下一个要执行（或恢复时要重跑）的节点、状态快照、步骤数与暂停提示。
 */
public record Checkpoint(String runId, WorkflowStatus status, String node,
                         Map<String, Object> state, String prompt, int steps, String error) {

    public Checkpoint {
        if (runId == null || runId.isBlank()) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        if (status == null) {
            throw new IllegalArgumentException("status 不能为空");
        }
        if (steps < 0) {
            throw new IllegalArgumentException("steps 不能为负数");
        }
        if ((status == WorkflowStatus.RUNNING || status == WorkflowStatus.WAITING_INPUT)
                && (node == null || node.isBlank())) {
            throw new IllegalArgumentException("进行中的断点必须包含待执行节点");
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        if (state != null) {
            for (Map.Entry<String, Object> entry : state.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) {
                    throw new IllegalArgumentException("断点 state 不能包含 null");
                }
                copy.put(entry.getKey(), entry.getValue());
            }
        }
        state = Collections.unmodifiableMap(copy);
    }
}
