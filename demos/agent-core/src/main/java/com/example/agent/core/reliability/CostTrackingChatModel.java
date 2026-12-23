package com.example.agent.core.reliability;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.ModelCallException;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolDefinition;

import java.util.List;
import java.util.Objects;

/**
 * 成本核算装饰器：调用成功后按响应中的真实 usage 记账；缺少 usage 时记未计费请求。
 */
public final class CostTrackingChatModel implements ChatModel {

    private final ChatModel delegate;
    private final String modelName;
    private final CostTracker tracker;

    public CostTrackingChatModel(ChatModel delegate, String modelName, CostTracker tracker) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        if (modelName == null || modelName.isBlank()) {
            throw new IllegalArgumentException("modelName 不能为空");
        }
        this.modelName = modelName;
        this.tracker = Objects.requireNonNull(tracker, "tracker");
    }

    @Override
    public ChatResponse chat(List<Message> messages, List<ToolDefinition> tools) {
        ChatResponse response = delegate.chat(messages, tools);
        if (response == null) {
            tracker.recordUnbilled();
            return null;
        }
        ChatResponse.Usage usage = response.usage();
        if (usage == null || usage.promptTokens() == null || usage.completionTokens() == null) {
            tracker.recordUnbilled();
            return response;
        }
        try {
            tracker.record(modelName, usage.promptTokens(), usage.completionTokens());
        } catch (IllegalArgumentException e) {
            throw new ModelCallException(ModelCallException.Kind.INVALID_RESPONSE,
                    "响应 usage 非法: " + e.getMessage(), e);
        }
        return response;
    }
}
