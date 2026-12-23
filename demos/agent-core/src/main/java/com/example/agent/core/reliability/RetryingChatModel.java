package com.example.agent.core.reliability;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.ModelCallException;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolDefinition;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * 重试装饰器：只对 ModelCallException 中可重试的瞬时错误做指数退避重试。
 * 鉴权/参数/解析类错误快速失败；等待被中断时恢复中断标记并停止重试。
 */
public final class RetryingChatModel implements ChatModel {

    @FunctionalInterface
    public interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;

        static Sleeper system() {
            return duration -> {
                if (!duration.isZero()) {
                    Thread.sleep(duration.toMillis());
                }
            };
        }
    }

    private final ChatModel delegate;
    private final RetryPolicy policy;
    private final Sleeper sleeper;

    public RetryingChatModel(ChatModel delegate, RetryPolicy policy) {
        this(delegate, policy, Sleeper.system());
    }

    public RetryingChatModel(ChatModel delegate, RetryPolicy policy, Sleeper sleeper) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.policy = Objects.requireNonNull(policy, "policy");
        this.sleeper = Objects.requireNonNull(sleeper, "sleeper");
    }

    @Override
    public ChatResponse chat(List<Message> messages, List<ToolDefinition> tools) {
        for (int attempt = 1; attempt <= policy.maxAttempts(); attempt++) {
            try {
                return delegate.chat(messages, tools);
            } catch (RuntimeException e) {
                boolean lastAttempt = attempt == policy.maxAttempts();
                if (!isRetryable(e) || lastAttempt) {
                    throw e;
                }
                Duration backoff = policy.backoffForAttempt(attempt);
                try {
                    sleeper.sleep(backoff);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new ModelCallException(ModelCallException.Kind.TIMEOUT,
                            "重试等待被中断（上次失败: " + e.getMessage() + "）", e);
                }
            }
        }
        throw new IllegalStateException("重试循环异常结束");
    }

    private static boolean isRetryable(RuntimeException e) {
        return e instanceof ModelCallException modelError && modelError.retryable();
    }
}
