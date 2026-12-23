package com.example.agent.core.tool;

import com.example.agent.core.model.ToolCall;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;

/**
 * 一批工具调用的执行器：
 * <ul>
 *   <li>整批都是「只读 + 幂等」且多于一个调用时，并行执行；</li>
 *   <li>只要混入写操作、未知工具或非幂等工具，整批串行，避免依赖与竞态；</li>
 *   <li>结果始终按输入顺序返回，保证 tool_call_id 对得上。</li>
 * </ul>
 */
public final class ParallelToolExecutor implements AutoCloseable {

    public record Result(ToolCall call, String content) {
    }

    private final Function<ToolCall, String> executor;
    private final Map<String, ToolAttributes> attributes;
    private final ExecutorService pool;

    public ParallelToolExecutor(Function<ToolCall, String> executor,
                                Map<String, ToolAttributes> attributes,
                                int maxParallelism) {
        this.executor = Objects.requireNonNull(executor, "executor");
        this.attributes = Objects.requireNonNull(attributes, "attributes");
        if (maxParallelism < 1) {
            throw new IllegalArgumentException("maxParallelism 必须 >= 1");
        }
        this.pool = Executors.newFixedThreadPool(maxParallelism, r -> {
            Thread thread = new Thread(r, "agent-tool-worker");
            thread.setDaemon(true);
            return thread;
        });
    }

    public List<Result> execute(List<ToolCall> calls) {
        if (calls == null || calls.isEmpty()) {
            return List.of();
        }
        boolean canParallel = calls.size() > 1 && calls.stream().allMatch(this::isSafeToParallel);
        if (!canParallel) {
            List<Result> results = new ArrayList<>(calls.size());
            for (ToolCall call : calls) {
                results.add(new Result(call, executor.apply(call)));
            }
            return results;
        }

        List<Future<String>> futures = new ArrayList<>(calls.size());
        for (ToolCall call : calls) {
            futures.add(pool.submit(() -> executor.apply(call)));
        }

        List<Result> results = new ArrayList<>(calls.size());
        for (int i = 0; i < calls.size(); i++) {
            try {
                results.add(new Result(calls.get(i), futures.get(i).get()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                futures.forEach(future -> future.cancel(true));
                throw new IllegalStateException("并行工具执行被中断", e);
            } catch (ExecutionException e) {
                Throwable cause = e.getCause() == null ? e : e.getCause();
                results.add(new Result(calls.get(i),
                        "ERROR: 工具执行失败: " + (cause.getMessage() == null
                                ? cause.getClass().getSimpleName() : cause.getMessage())));
            }
        }
        return results;
    }

    private boolean isSafeToParallel(ToolCall call) {
        if (call == null || call.function() == null) {
            return false;
        }
        ToolAttributes tool = attributes.get(call.function().name());
        return tool != null && tool.sideEffect().isReadOnly() && tool.idempotent();
    }

    @Override
    public void close() {
        pool.shutdownNow();
    }
}
