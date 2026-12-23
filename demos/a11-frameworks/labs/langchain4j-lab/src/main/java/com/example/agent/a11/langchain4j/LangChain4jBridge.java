package com.example.agent.a11.langchain4j;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * LangChain4j 桥接示例：输入映射为 LangChain4j 消息列表，调用其 ChatModel 并提取文本。
 * 真实项目里可由 OpenAiChatModel.builder().baseUrl(...).apiKey(...).modelName(...).build() 创建。
 */
public final class LangChain4jBridge {

    private final ChatModel delegate;

    public LangChain4jBridge(ChatModel delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public String ask(String systemPrompt, String userPrompt) {
        if (userPrompt == null || userPrompt.isBlank()) {
            throw new IllegalArgumentException("userPrompt 不能为空");
        }
        List<ChatMessage> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(SystemMessage.from(systemPrompt));
        }
        messages.add(UserMessage.from(userPrompt));

        ChatResponse response = delegate.chat(messages);
        if (response == null || response.aiMessage() == null) {
            throw new IllegalStateException("LangChain4j 响应缺少 aiMessage");
        }
        AiMessage aiMessage = response.aiMessage();
        return aiMessage.text() == null ? "" : aiMessage.text();
    }
}
