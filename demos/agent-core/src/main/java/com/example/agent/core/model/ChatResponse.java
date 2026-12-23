package com.example.agent.core.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Chat Completions 响应中我们关心的字段。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChatResponse(String id, List<Choice> choices, Usage usage) {

    public Message firstMessage() {
        if (choices == null || choices.isEmpty()) {
            throw new IllegalStateException("模型响应中没有 choices");
        }
        return choices.get(0).message();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Choice(
            Integer index,
            Message message,
            @JsonProperty("finish_reason") String finishReason
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Usage(
            @JsonProperty("prompt_tokens") Integer promptTokens,
            @JsonProperty("completion_tokens") Integer completionTokens,
            @JsonProperty("total_tokens") Integer totalTokens
    ) {
    }
}
