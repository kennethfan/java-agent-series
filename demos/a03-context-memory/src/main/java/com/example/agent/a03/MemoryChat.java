package com.example.agent.a03;

import com.example.agent.core.context.ContextAssembler;
import com.example.agent.core.context.RollingConversationMemory;
import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.memory.InMemoryLongTermStore;
import com.example.agent.core.memory.MemoryRecord;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;

import java.util.List;
import java.util.Objects;

/**
 * 把短期滚动记忆、长期记忆检索和上下文拼装串起来的最小聊天入口。
 */
public final class MemoryChat {

    private final ChatModel model;
    private final RollingConversationMemory shortTerm;
    private final InMemoryLongTermStore longTerm;
    private final ContextAssembler assembler;
    private final String systemPrompt;

    public MemoryChat(ChatModel model,
                      RollingConversationMemory shortTerm,
                      InMemoryLongTermStore longTerm,
                      ContextAssembler assembler,
                      String systemPrompt) {
        this.model = Objects.requireNonNull(model, "model");
        this.shortTerm = Objects.requireNonNull(shortTerm, "shortTerm");
        this.longTerm = Objects.requireNonNull(longTerm, "longTerm");
        this.assembler = Objects.requireNonNull(assembler, "assembler");
        this.systemPrompt = systemPrompt == null ? "" : systemPrompt;
    }

    /** 问一轮：检索长期记忆 → 拼装上下文 → 调模型 → 写入短期记忆。 */
    public String ask(String userInput) {
        List<MemoryRecord> memories = longTerm.search(userInput, 3).stream()
                .map(InMemoryLongTermStore.ScoredMemory::record)
                .toList();
        List<Message> messages = assembler.assemble(
                systemPrompt, shortTerm.summary(), memories,
                shortTerm.recentMessages(), userInput);
        ChatResponse response = model.chat(messages, List.of());
        Message assistant = response.firstMessage();
        String answer = assistant.content() == null ? "" : assistant.content();
        shortTerm.addTurn(List.of(Message.user(userInput), Message.assistant(answer, null)));
        return answer;
    }

    public RollingConversationMemory shortTerm() {
        return shortTerm;
    }
}
