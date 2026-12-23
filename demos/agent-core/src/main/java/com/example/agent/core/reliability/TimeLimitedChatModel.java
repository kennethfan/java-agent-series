package com.example.agent.core.reliability;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.ModelCallException;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolDefinition;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 为一次模型调用加上总超时：在独立线程执行，超时后取消并抛 ModelCallException(TIMEOUT)。
 * 注意：取消只是本地中断，不代表远端服务已经停止计费/执行。
 */
public final class TimeLimitedChatModel implements ChatModel, AutoCloseable {

    private static final AtomicInteger THREAD_SEQ = new AtomicInteger(1);

    private final ChatModel delegate;
    private final Duration timeout;
    private final ExecutorService executor;
    private final boolean ownsExecutor;

    public TimeLimitedChatModel(ChatModel delegate, Duration timeout) {
        this(delegate, timeout, newExecutor(), true);
    }

    public TimeLimitedChatModel(ChatModel delegate, Duration timeout, ExecutorService executor) {
        this(delegate, timeout, executor, false);
    }

    private TimeLimitedChatModel(ChatModel delegate, Duration timeout,
                                 ExecutorService executor, boolean ownsExecutor) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        Objects.requireNonNull(timeout, "timeout");
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout 必须大于 0");
        }
        this.timeout = timeout;
        this.executor = Objects.requireNonNull(executor, "executor");
        this.ownsExecutor = ownsExecutor;
    }

    private static ExecutorService newExecutor() {
        return Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable,
                    "model-call-timeout-" + THREAD_SEQ.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        });
    }

    @Override
    public ChatResponse chat(List<Message> messages, List<ToolDefinition> tools) {
        Future<ChatResponse> future;
        try {
            future = executor.submit(() -> delegate.chat(messages, tools));
        } catch (RejectedExecutionException e) {
            throw new ModelCallException(ModelCallException.Kind.CLIENT_ERROR,
                    "模型调用执行器不可用", e);
        }
        try {
            return future.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new ModelCallException(ModelCallException.Kind.TIMEOUT,
                    "模型调用超时（" + timeout.toMillis() + " ms）", e);
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new ModelCallException(ModelCallException.Kind.TIMEOUT,
                    "模型调用被中断", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new ModelCallException(ModelCallException.Kind.SERVER_ERROR,
                    "模型调用执行异常: " + cause, cause);
        }
    }

    @Override
    public void close() {
        if (ownsExecutor) {
            executor.shutdownNow();
        }
    }
}
