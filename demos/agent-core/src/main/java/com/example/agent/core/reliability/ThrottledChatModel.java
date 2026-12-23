package com.example.agent.core.reliability;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.ModelCallException;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolDefinition;

import java.util.List;
import java.util.Objects;

/**
 * 本地限流 + 并发保护装饰器：先抢并发许可，再扣令牌；任一不满足快速失败并抛 RATE_LIMITED。
 * 许可在 finally 中释放，模型异常也不会泄漏。
 */
public final class ThrottledChatModel implements ChatModel {

    private final ChatModel delegate;
    private final TokenBucketRateLimiter rateLimiter;
    private final ConcurrencyLimiter concurrency;

    public ThrottledChatModel(ChatModel delegate, TokenBucketRateLimiter rateLimiter,
                              ConcurrencyLimiter concurrency) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter");
        this.concurrency = Objects.requireNonNull(concurrency, "concurrency");
    }

    @Override
    public ChatResponse chat(List<Message> messages, List<ToolDefinition> tools) {
        if (!concurrency.tryAcquire()) {
            throw new ModelCallException(ModelCallException.Kind.RATE_LIMITED,
                    "并发已满，快速失败（load shedding）");
        }
        try {
            if (!rateLimiter.tryAcquire()) {
                throw new ModelCallException(ModelCallException.Kind.RATE_LIMITED,
                        "本地令牌桶限流，请稍后重试");
            }
            return delegate.chat(messages, tools);
        } finally {
            concurrency.release();
        }
    }
}
