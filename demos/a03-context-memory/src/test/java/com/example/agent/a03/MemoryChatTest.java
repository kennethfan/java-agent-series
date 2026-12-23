package com.example.agent.a03;

import com.example.agent.core.context.ContextAssembler;
import com.example.agent.core.context.HeuristicTokenEstimator;
import com.example.agent.core.context.RollingConversationMemory;
import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.memory.HashingEmbedder;
import com.example.agent.core.memory.InMemoryLongTermStore;
import com.example.agent.core.memory.MemoryRecord;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemoryChatTest {

    @Test
    void injectsLongTermMemoryKeepsHistoryAndAppendsTurn() {
        InMemoryLongTermStore longTerm = new InMemoryLongTermStore(new HashingEmbedder(256));
        longTerm.remember(new MemoryRecord("pref_java", "用户常用 Java 工具链是 JDK 17 和 Maven 3.9。"));
        longTerm.remember(new MemoryRecord("food", "用户喜欢在周末做川菜。"));

        RollingConversationMemory shortTerm = new RollingConversationMemory(
                1000, new HeuristicTokenEstimator(), (previous, older) -> "unused");

        Deque<String> answers = new ArrayDeque<>(List.of("JDK 17 和 Maven 3.9。", "你正在学习 Java Agent 开发实战系列。"));
        List<List<Message>> requests = new ArrayList<>();
        ChatModel model = (messages, tools) -> {
            requests.add(List.copyOf(messages));
            return answer(answers.removeFirst());
        };

        MemoryChat chat = new MemoryChat(model, shortTerm, longTerm, new ContextAssembler(), "你是助手。");

        String first = chat.ask("我常用什么 Java 工具链？");
        assertEquals("JDK 17 和 Maven 3.9。", first);

        List<Message> firstRequest = requests.get(0);
        assertEquals("system", firstRequest.get(0).role());
        assertTrue(firstRequest.get(0).content().contains("JDK 17"));
        assertTrue(firstRequest.get(0).content().contains("<memory>"));
        assertEquals("我常用什么 Java 工具链？", firstRequest.get(firstRequest.size() - 1).content());
        assertEquals(2, shortTerm.recentMessages().size());

        chat.ask("我在学习哪个系列？");
        List<Message> secondRequest = requests.get(1);
        // system + 上一轮 user/assistant + 当前 user
        assertEquals(4, secondRequest.size());
        assertEquals("我常用什么 Java 工具链？", secondRequest.get(1).content());
        assertEquals("assistant", secondRequest.get(2).role());
        assertEquals("我在学习哪个系列？", secondRequest.get(3).content());
        assertEquals(4, shortTerm.recentMessages().size());
    }

    private static ChatResponse answer(String content) {
        Message message = Message.assistant(content, null);
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, message, "stop")), null);
    }
}
