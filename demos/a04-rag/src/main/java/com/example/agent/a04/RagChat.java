package com.example.agent.a04;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.rag.CitationValidator;
import com.example.agent.core.rag.RagHit;
import com.example.agent.core.rag.RagPromptBuilder;
import com.example.agent.core.rag.RagRetriever;

import java.util.List;
import java.util.Objects;

/**
 * 最小 RAG 问答：检索 topN → 编号注入上下文 → 调模型 → 校验引用编号。
 */
public final class RagChat {

    public record Answer(String text, List<RagHit> hits, CitationValidator.CitationReport citations) {
    }

    private final ChatModel model;
    private final RagRetriever retriever;
    private final RagPromptBuilder promptBuilder;
    private final String systemPrompt;

    public RagChat(ChatModel model, RagRetriever retriever,
                   RagPromptBuilder promptBuilder, String systemPrompt) {
        this.model = Objects.requireNonNull(model, "model");
        this.retriever = Objects.requireNonNull(retriever, "retriever");
        this.promptBuilder = Objects.requireNonNull(promptBuilder, "promptBuilder");
        this.systemPrompt = systemPrompt == null ? "" : systemPrompt;
    }

    public Answer ask(String question, int candidateK, int topN) {
        List<RagHit> hits = retriever.retrieve(question, candidateK, topN);
        List<Message> messages = promptBuilder.build(systemPrompt, question, hits);
        ChatResponse response = model.chat(messages, List.of());
        String answer = response.firstMessage().content();
        if (answer == null) {
            answer = "";
        }
        return new Answer(answer, hits, CitationValidator.validate(answer, hits.size()));
    }
}
