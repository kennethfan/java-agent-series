package com.example.agent.core.reliability;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolDefinition;

import java.util.List;
import java.util.Objects;

/**
 * 熔断装饰器：调用前检查熔断器，成功/异常记录结果；熔断打开时抛 ModelCallException(CIRCUIT_OPEN)。
 */
public final class CircuitBreakingChatModel implements ChatModel {

    private final ChatModel delegate;
    private final CircuitBreaker breaker;

    public CircuitBreakingChatModel(ChatModel delegate, CircuitBreaker breaker) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.breaker = Objects.requireNonNull(breaker, "breaker");
    }

    public CircuitBreaker breaker() {
        return breaker;
    }

    @Override
    public ChatResponse chat(List<Message> messages, List<ToolDefinition> tools) {
        breaker.beforeCall();
        try {
            ChatResponse response = delegate.chat(messages, tools);
            breaker.recordSuccess();
            return response;
        } catch (RuntimeException e) {
            breaker.recordFailure();
            throw e;
        }
    }
}
