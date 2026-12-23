package com.example.agent.core.multi;

import java.util.List;

/**
 * Supervisor 一次协作的运行结果与完整轨迹。
 */
public record SupervisorResult(Status status, String answer, List<TraceEvent> trace,
                               int workerCalls, int handoffs, String error) {

    public enum Status {
        COMPLETED, FAILED
    }

    public SupervisorResult {
        if (status == null) {
            throw new IllegalArgumentException("status 不能为空");
        }
        if (workerCalls < 0) {
            throw new IllegalArgumentException("workerCalls 不能为负数");
        }
        if (handoffs < 0) {
            throw new IllegalArgumentException("handoffs 不能为负数");
        }
        trace = trace == null ? List.of() : List.copyOf(trace);
        if (status == Status.COMPLETED) {
            requireText(answer, "COMPLETED 的 answer");
            error = null;
        } else {
            requireText(error, "FAILED 的 error");
            answer = null;
        }
    }

    public boolean completed() {
        return status == Status.COMPLETED;
    }

    public boolean failed() {
        return status == Status.FAILED;
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
