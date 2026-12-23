package com.example.agent.x02;

import com.example.agent.core.model.ToolCall;
import com.example.agent.core.tool.ParallelToolExecutor;
import com.example.agent.core.tool.ToolAttributes;
import com.example.agent.core.tool.ToolRegistry;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 基于 JDK 21 虚拟线程的工具批次执行器：
 * - 整批都是只读 + 幂等时才并发；混入写/非幂等/未知工具时整批串行（沿用 A2 的安全并行原则）；
 * - 每个并发调用都跑在自己的虚拟线程上，阻塞 I/O 不需要占用平台线程池；
 * - 虚拟线程不是限流器：用 Semaphore 限制对下游（DB/HTTP）同时在途调用数；
 * - 整批超时后取消未完成调用（interrupt 虚拟线程）；结果始终按输入顺序返回。
 */
public final class VirtualThreadToolRunner implements AutoCloseable {

    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(5);

    private final ToolRegistry registry;
    private final Map<String, ToolAttributes> attributes;
    private final Semaphore inFlight;
    private final Duration timeout;
    private final ExecutorService executor;

    public VirtualThreadToolRunner(ToolRegistry registry,
                                   Map<String, ToolAttributes> attributes,
                                   int maxInFlight,
                                   Duration timeout) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.attributes = Objects.requireNonNull(attributes, "attributes");
        if (maxInFlight < 1) {
            throw new IllegalArgumentException("maxInFlight 必须 >= 1");
        }
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout 必须大于 0");
        }
        this.inFlight = new Semaphore(maxInFlight);
        this.timeout = timeout;
        this.executor = Executors.newVirtualThreadPerTaskExecutor();
    }

    public List<ParallelToolExecutor.Result> execute(List<ToolCall> calls) {
        if (calls == null) {
            throw new IllegalArgumentException("calls 不能为 null");
        }
        if (calls.isEmpty()) {
            return List.of();
        }
        boolean safeToParallel = calls.size() > 1 && calls.stream().allMatch(this::isSafeToParallel);
        return safeToParallel ? executeParallel(calls) : executeSerial(calls);
    }

    private List<ParallelToolExecutor.Result> executeParallel(List<ToolCall> calls) {
        List<Future<String>> futures = new ArrayList<>(calls.size());
        for (ToolCall call : calls) {
            futures.add(executor.submit(() -> runLimited(call)));
        }
        List<ParallelToolExecutor.Result> results = new ArrayList<>(calls.size());
        long deadline = System.nanoTime() + timeout.toNanos();
        boolean timedOut = false;
        for (int i = 0; i < calls.size(); i++) {
            if (timedOut) {
                results.add(new ParallelToolExecutor.Result(calls.get(i), timeoutText()));
                continue;
            }
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                futures.forEach(future -> future.cancel(true));
                timedOut = true;
                results.add(new ParallelToolExecutor.Result(calls.get(i), timeoutText()));
                continue;
            }
            try {
                results.add(new ParallelToolExecutor.Result(calls.get(i),
                        futures.get(i).get(remaining, TimeUnit.NANOSECONDS)));
            } catch (TimeoutException e) {
                futures.forEach(future -> future.cancel(true));
                timedOut = true;
                results.add(new ParallelToolExecutor.Result(calls.get(i), timeoutText()));
            } catch (InterruptedException e) {
                futures.forEach(future -> future.cancel(true));
                Thread.currentThread().interrupt();
                throw new IllegalStateException("并行工具执行被中断", e);
            } catch (ExecutionException e) {
                Throwable cause = e.getCause() == null ? e : e.getCause();
                results.add(new ParallelToolExecutor.Result(calls.get(i),
                        "ERROR: 工具执行失败: " + (cause.getMessage() == null
                                ? cause.getClass().getSimpleName() : cause.getMessage())));
            }
        }
        return results;
    }

    private List<ParallelToolExecutor.Result> executeSerial(List<ToolCall> calls) {
        List<ParallelToolExecutor.Result> results = new ArrayList<>(calls.size());
        boolean aborted = false;
        for (ToolCall call : calls) {
            if (aborted) {
                results.add(new ParallelToolExecutor.Result(call, "ERROR: 前序调用超时，批次已中止"));
                continue;
            }
            Future<String> future = executor.submit(() -> runLimited(call));
            try {
                results.add(new ParallelToolExecutor.Result(call, future.get(timeout.toNanos(), TimeUnit.NANOSECONDS)));
            } catch (TimeoutException e) {
                future.cancel(true);
                aborted = true;
                results.add(new ParallelToolExecutor.Result(call, timeoutText()));
            } catch (InterruptedException e) {
                future.cancel(true);
                Thread.currentThread().interrupt();
                throw new IllegalStateException("串行工具执行被中断", e);
            } catch (ExecutionException e) {
                Throwable cause = e.getCause() == null ? e : e.getCause();
                results.add(new ParallelToolExecutor.Result(call,
                        "ERROR: 工具执行失败: " + (cause.getMessage() == null
                                ? cause.getClass().getSimpleName() : cause.getMessage())));
            }
        }
        return results;
    }

    private String runLimited(ToolCall call) {
        boolean acquired = false;
        try {
            inFlight.acquire();
            acquired = true;
            return registry.execute(call);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "ERROR: 工具执行被中断";
        } finally {
            if (acquired) {
                inFlight.release();
            }
        }
    }

    private boolean isSafeToParallel(ToolCall call) {
        if (call == null || call.function() == null) {
            return false;
        }
        ToolAttributes tool = attributes.get(call.function().name());
        return tool != null && tool.sideEffect().isReadOnly() && tool.idempotent();
    }

    private String timeoutText() {
        return "ERROR: 工具执行超时（" + timeout.toMillis() + " ms）";
    }

    /**
     * 关闭执行器并等待任务结束（JDK 21 的 ExecutorService.close 语义）。
     * 若业务工具可能忽略中断而永久阻塞，调用方应先缩小超时或使用 shutdownNow + 超时兜底。
     */
    @Override
    public void close() {
        executor.close();
    }
}
