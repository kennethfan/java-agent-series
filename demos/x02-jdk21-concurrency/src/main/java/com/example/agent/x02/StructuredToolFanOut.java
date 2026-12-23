package com.example.agent.x02;

import com.example.agent.core.model.ToolCall;
import com.example.agent.core.tool.ToolRegistry;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.StructuredTaskScope;
import java.util.concurrent.TimeoutException;

/**
 * JDK 21 结构化并发（preview API，JEP 453）的 Agent 工具扇出封装：
 * - executeAllOrNothing：全部工具成功才返回；任一失败/超时立即取消并等待其余任务；
 * - firstSuccess：多个来源竞速，第一个成功即返回并取消仍慢的来源。
 *
 * <p>StructuredTaskScope 在 JDK 21 是 preview API，需要 --enable-preview（编译与运行）。
 * 更高 JDK 的 API 有调整，升级时需重新核对与迁移。</p>
 */
public final class StructuredToolFanOut {

    private StructuredToolFanOut() {
    }

    /** 全部工具成功才返回（顺序与输入一致）；工具返回 ERROR 文本视为失败并触发取消。 */
    public static List<String> executeAllOrNothing(ToolRegistry registry, List<ToolCall> calls,
                                                    Duration timeout)
            throws InterruptedException, TimeoutException, ExecutionException {
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(calls, "calls");
        validateTimeout(timeout);
        if (calls.isEmpty()) {
            return List.of();
        }
        try (var scope = new StructuredTaskScope.ShutdownOnFailure()) {
            List<StructuredTaskScope.Subtask<String>> subtasks = new ArrayList<>(calls.size());
            for (ToolCall call : calls) {
                Objects.requireNonNull(call, "call");
                subtasks.add(scope.fork(() -> {
                    String result = registry.execute(call);
                    if (result.startsWith("ERROR:")) {
                        throw new IllegalStateException(result);
                    }
                    return result;
                }));
            }
            scope.joinUntil(Instant.now().plus(timeout));
            scope.throwIfFailed();
            List<String> results = new ArrayList<>(subtasks.size());
            for (StructuredTaskScope.Subtask<String> subtask : subtasks) {
                results.add(subtask.get());
            }
            return List.copyOf(results);
        }
    }

    /** 多个来源竞速：第一个成功结果获胜，其余任务在作用域关闭时被取消。 */
    public static <T> T firstSuccess(List<Callable<T>> tasks, Duration timeout)
            throws InterruptedException, TimeoutException, ExecutionException {
        Objects.requireNonNull(tasks, "tasks");
        if (tasks.isEmpty()) {
            throw new IllegalArgumentException("tasks 不能为空");
        }
        validateTimeout(timeout);
        try (var scope = new StructuredTaskScope.ShutdownOnSuccess<T>()) {
            for (Callable<T> task : tasks) {
                Objects.requireNonNull(task, "task");
                scope.fork(task);
            }
            scope.joinUntil(Instant.now().plus(timeout));
            return scope.result();
        }
    }

    private static void validateTimeout(Duration timeout) {
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout 必须大于 0");
        }
    }
}
