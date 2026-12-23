package com.example.agent.core.context;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 用模型生成滚动摘要：合并旧摘要与新增对话，只保留事实、偏好、决定和待办。
 * 摘要是有损压缩，关键事实仍应保留原始记录或写入长期记忆。
 */
public final class LlmConversationSummarizer implements ConversationSummarizer {

    private final ChatModel model;

    public LlmConversationSummarizer(ChatModel model) {
        this.model = Objects.requireNonNull(model, "model");
    }

    @Override
    public String summarize(String previousSummary, List<Message> olderMessages) {
        String transcript = olderMessages.stream()
                .map(message -> message.role() + ": "
                        + (message.content() == null ? "" : message.content()))
                .collect(Collectors.joining("\n"));
        String previous = (previousSummary == null || previousSummary.isBlank())
                ? "（无）" : previousSummary;
        List<Message> prompt = List.of(
                Message.system("你是对话摘要助手。合并旧摘要与新增对话，只保留事实、用户偏好、关键决定和未完成事项；"
                        + "不要编造，不要添加对话中没有的信息。用简洁中文输出。"),
                Message.user("旧摘要：\n" + previous + "\n\n新增对话：\n" + transcript));
        ChatResponse response = model.chat(prompt, List.of());
        Message message = response.firstMessage();
        String content = message.content();
        return content == null ? "" : content.trim();
    }
}
