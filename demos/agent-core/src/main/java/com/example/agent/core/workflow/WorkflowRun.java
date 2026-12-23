package com.example.agent.core.workflow;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 一次工作流调用（start / resume）的结果快照。
 */
public record WorkflowRun(String runId, WorkflowStatus status, Map<String, Object> state,
                          String prompt, int steps, String error) {

    public WorkflowRun {
        if (runId == null || runId.isBlank()) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        if (status == null) {
            throw new IllegalArgumentException("status 不能为空");
        }
        if (steps < 0) {
            throw new IllegalArgumentException("steps 不能为负数");
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        if (state != null) {
            for (Map.Entry<String, Object> entry : state.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) {
                    throw new IllegalArgumentException("运行结果 state 不能包含 null");
                }
                copy.put(entry.getKey(), entry.getValue());
            }
        }
        state = Collections.unmodifiableMap(copy);
    }

    public boolean completed() {
        return status == WorkflowStatus.COMPLETED;
    }

    public boolean waitingInput() {
        return status == WorkflowStatus.WAITING_INPUT;
    }

    public boolean failed() {
        return status == WorkflowStatus.FAILED;
    }
}
