package com.example.agent.core.obs;

import com.example.agent.core.context.TokenEstimator;
import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import com.example.agent.core.model.ToolDefinition;

import java.util.List;
import java.util.Objects;

/**
 * ChatModel 装饰器：为每次模型调用记录 GenAI 风格 Span。
 * 优先使用响应中的 usage；缺失时用 TokenEstimator 估算，并明确标记为估算值。
 */
public final class ObservedChatModel implements ChatModel {

    private final ChatModel delegate;
    private final TraceRecorder recorder;
    private final TokenEstimator estimator;
    private final String provider;
    private final String model;

    public ObservedChatModel(ChatModel delegate, TraceRecorder recorder,
                             TokenEstimator estimator, String provider, String model) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.estimator = Objects.requireNonNull(estimator, "estimator");
        if (provider == null || provider.isBlank()) {
            throw new IllegalArgumentException("provider 不能为空");
        }
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("model 不能为空");
        }
        this.provider = provider;
        this.model = model;
    }

    @Override
    public ChatResponse chat(List<Message> messages, List<ToolDefinition> tools) {
        TraceRecorder.SpanHandle span = recorder.start("chat " + model, TraceSpan.Kind.CHAT);
        span.attr(GenAiSemconv.OPERATION_NAME, "chat")
                .attr(GenAiSemconv.PROVIDER_NAME, provider)
                .attr(GenAiSemconv.REQUEST_MODEL, model);
        try {
            ChatResponse response = delegate.chat(messages, tools);
            ChatResponse.Usage usage = response.usage();
            long inputTokens;
            long outputTokens;
            boolean estimated;
            if (usage != null && usage.promptTokens() != null
                    && usage.completionTokens() != null) {
                inputTokens = usage.promptTokens();
                outputTokens = usage.completionTokens();
                estimated = false;
            } else {
                inputTokens = estimator.estimateAll(messages == null ? List.of() : messages);
                outputTokens = estimateOutput(response);
                estimated = true;
            }
            span.attr(GenAiSemconv.USAGE_INPUT_TOKENS, inputTokens)
                    .attr(GenAiSemconv.USAGE_OUTPUT_TOKENS, outputTokens)
                    .attr("gen_ai.usage.estimated", estimated)
                    .ok();
            return response;
        } catch (RuntimeException e) {
            span.error(e.getClass().getSimpleName(), e.getMessage());
            throw e;
        } finally {
            span.close();
        }
    }

    private long estimateOutput(ChatResponse response) {
        try {
            Message message = response.firstMessage();
            long tokens = 0;
            if (message.content() != null) {
                tokens += estimator.estimate(message.content());
            }
            List<ToolCall> calls = message.toolCalls();
            if (calls != null) {
                for (ToolCall call : calls) {
                    if (call.function() != null) {
                        tokens += estimator.estimate(call.function().name() == null
                                ? "" : call.function().name());
                        tokens += estimator.estimate(call.function().arguments() == null
                                ? "" : call.function().arguments());
                    }
                }
            }
            return tokens;
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
