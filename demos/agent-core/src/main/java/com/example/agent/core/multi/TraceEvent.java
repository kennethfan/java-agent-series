package com.example.agent.core.multi;

/**
 * 单次协作的轨迹事件：委派、交接、Worker 成功/失败、最终回答或错误。
 * 用于调试多 Agent 的失败传播、成本与循环问题。
 */
public record TraceEvent(int seq, Kind kind, String from, String to,
                         String taskId, String detail) {

    public enum Kind {
        DELEGATE, HANDOFF, WORKER_DONE, WORKER_FAILED, FINAL, ERROR
    }

    public TraceEvent {
        if (seq < 1) {
            throw new IllegalArgumentException("seq 必须 >= 1");
        }
        if (kind == null) {
            throw new IllegalArgumentException("kind 不能为空");
        }
        requireText(from, "from");
        requireText(to, "to");
        requireText(taskId, "taskId");
        requireText(detail, "detail");
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
