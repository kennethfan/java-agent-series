package com.example.agent.core.context;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmConversationSummarizerTest {

    @Test
    void mergesPreviousSummaryAndOlderTranscript() {
        List<List<Message>> requests = new ArrayList<>();
        ChatModel model = (messages, tools) -> {
            requests.add(List.copyOf(messages));
            return answer("  新摘要  ");
        };

        LlmConversationSummarizer summarizer = new LlmConversationSummarizer(model);
        String result = summarizer.summarize("旧摘要",
                List.of(Message.user("你好"), Message.assistant("你好，有什么可以帮你？", null)));

        assertEquals("新摘要", result);
        List<Message> prompt = requests.get(0);
        assertEquals(2, prompt.size());
        assertTrue(prompt.get(1).content().contains("旧摘要"));
        assertTrue(prompt.get(1).content().contains("user: 你好"));
        assertTrue(prompt.get(1).content().contains("assistant: 你好"));
    }

    private static ChatResponse answer(String content) {
        Message message = Message.assistant(content, null);
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, message, "stop")), null);
    }
}
