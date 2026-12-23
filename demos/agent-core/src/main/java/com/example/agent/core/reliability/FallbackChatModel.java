package com.example.agent.core.reliability;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.ModelCallException;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolDefinition;

import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * 降级装饰器：主模型出现可用性故障（可重试错误/熔断打开）时切换到备用模型。
 * 鉴权、参数、解析等非瞬时错误默认不降级，避免掩盖配置问题。
 */
public final class FallbackChatModel implements ChatModel {

    private final ChatModel primary;
    private final ChatModel fallback;
    private final Predicate<RuntimeException> fallbackOn;

    public FallbackChatModel(ChatModel primary, ChatModel fallback) {
        this(primary, fallback, FallbackChatModel::defaultFallbackOn);
    }

    public FallbackChatModel(ChatModel primary, ChatModel fallback,
                             Predicate<RuntimeException> fallbackOn) {
        this.primary = Objects.requireNonNull(primary, "primary");
        this.fallback = Objects.requireNonNull(fallback, "fallback");
        this.fallbackOn = Objects.requireNonNull(fallbackOn, "fallbackOn");
    }

    public static boolean defaultFallbackOn(RuntimeException e) {
        return e instanceof ModelCallException modelError
                && (modelError.retryable()
                || modelError.kind() == ModelCallException.Kind.CIRCUIT_OPEN);
    }

    @Override
    public ChatResponse chat(List<Message> messages, List<ToolDefinition> tools) {
        try {
            return primary.chat(messages, tools);
        } catch (RuntimeException e) {
            if (fallbackOn.test(e)) {
                return fallback.chat(messages, tools);
            }
            throw e;
        }
    }
}
