package com.example.agent.a11.springai;

import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Spring AI 桥接示例：把业务侧输入映射为 Spring AI Prompt，再从中性文本返回。
 * 真实项目里 delegate 来自 Spring 容器（new OpenAiChatModel(...) 或 starter 自动配置），
 * 迁移时只替换适配器，不让业务层直接依赖 Spring AI 类型。
 */
public final class SpringAiBridge {

    private final org.springframework.ai.chat.model.ChatModel delegate;

    public SpringAiBridge(org.springframework.ai.chat.model.ChatModel delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public String ask(String systemPrompt, String userPrompt) {
        if (userPrompt == null || userPrompt.isBlank()) {
            throw new IllegalArgumentException("userPrompt 不能为空");
        }
        List<Message> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isBlank()) {
            messages.add(new SystemMessage(systemPrompt));
        }
        messages.add(new UserMessage(userPrompt));

        ChatResponse response = delegate.call(new Prompt(messages));
        if (response == null) {
            throw new IllegalStateException("Spring AI 返回 null");
        }
        Generation result = response.getResult();
        if (result == null || result.getOutput() == null) {
            throw new IllegalStateException("Spring AI 响应缺少输出");
        }
        String text = result.getOutput().getText();
        return text == null ? "" : text;
    }
}
