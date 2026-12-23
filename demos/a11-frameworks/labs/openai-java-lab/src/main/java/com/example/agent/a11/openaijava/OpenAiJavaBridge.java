package com.example.agent.a11.openaijava;

import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.models.chat.completions.ChatCompletion;
import com.openai.models.chat.completions.ChatCompletionCreateParams;
import com.openai.models.completions.CompletionUsage;

import java.time.Duration;
import java.util.Objects;

/**
 * openai-java 5.10.0 最小示例：用官方 SDK 调 OpenAI 兼容 Chat Completions。
 * 它只是模型 SDK，不提供 Agent 循环；迁移时可以用它替换自研 HTTP 客户端，保留自己的内核。
 */
public final class OpenAiJavaBridge implements AutoCloseable {

    private final OpenAIClient client;
    private final String model;

    public OpenAiJavaBridge(String baseUrl, String apiKey, String model) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new IllegalArgumentException("baseUrl 不能为空");
        }
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException("apiKey 不能为空");
        }
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("model 不能为空");
        }
        this.client = OpenAIOkHttpClient.builder()
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .maxRetries(0)
                .timeout(Duration.ofSeconds(10))
                .build();
        this.model = model;
    }

    public Answer ask(String systemPrompt, String userPrompt) {
        if (userPrompt == null || userPrompt.isBlank()) {
            throw new IllegalArgumentException("userPrompt 不能为空");
        }
        ChatCompletionCreateParams.Builder params = ChatCompletionCreateParams.builder()
                .model(model);
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            params.addSystemMessage(systemPrompt);
        }
        params.addUserMessage(userPrompt);

        ChatCompletion completion = client.chat().completions().create(params.build());
        ChatCompletion.Choice choice = completion.choicesOrThrow().get(0);
        String text = choice.messageOrThrow().content().orElse("");
        long inputTokens = 0L;
        long outputTokens = 0L;
        var usage = completion.usage();
        if (usage.isPresent()) {
            CompletionUsage value = usage.get();
            inputTokens = value.promptTokensOrThrow();
            outputTokens = value.completionTokensOrThrow();
        }
        return new Answer(text, inputTokens, outputTokens);
    }

    @Override
    public void close() {
        client.close();
    }

    public record Answer(String text, long inputTokens, long outputTokens) {

        public Answer {
            Objects.requireNonNull(text, "text");
        }
    }
}
