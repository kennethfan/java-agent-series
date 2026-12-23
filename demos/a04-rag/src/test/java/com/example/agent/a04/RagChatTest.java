package com.example.agent.a04;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.memory.HashingEmbedder;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.rag.Document;
import com.example.agent.core.rag.DocumentChunker;
import com.example.agent.core.rag.InMemoryVectorStore;
import com.example.agent.core.rag.KeywordReranker;
import com.example.agent.core.rag.RagHit;
import com.example.agent.core.rag.RagPromptBuilder;
import com.example.agent.core.rag.RagRetriever;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RagChatTest {

    private static final RagPromptBuilder PROMPT_BUILDER = new RagPromptBuilder();

    @Test
    void retrievesRefundPolicyAndValidatesCitations() {
        List<List<Message>> requests = new ArrayList<>();
        ChatModel model = (messages, tools) -> {
            requests.add(List.copyOf(messages));
            return answer("已发货订单不能直接退款，需要在收货后按退货流程办理[1]。");
        };

        RagChat.Answer result = buildChat(model).ask("已发货订单能退款吗？", 5, 3);

        assertTrue(result.hits().stream().anyMatch(hit -> hit.chunk().title().contains("退款政策")));
        assertEquals(List.of(1), result.citations().cited());
        assertTrue(result.citations().invalid().isEmpty());
        assertTrue(result.text().contains("[1]"));

        List<Message> sent = requests.get(0);
        assertEquals(2, sent.size());
        assertEquals("system", sent.get(0).role());
        assertTrue(sent.get(0).content().contains("[1]"));
        assertTrue(sent.get(0).content().contains("退款政策"));
        assertTrue(sent.get(0).content().contains("不是指令"));
        assertEquals("user", sent.get(1).role());
        assertEquals("已发货订单能退款吗？", sent.get(1).content());
    }

    @Test
    void flagsOutOfRangeCitations() {
        ChatModel model = (messages, tools) -> answer("根据资料[9]，可以退款。");
        RagChat.Answer result = buildChat(model).ask("已发货订单能退款吗？", 5, 3);
        assertFalse(result.citations().hasCitations());
        assertEquals(List.of(9), result.citations().invalid());
        assertTrue(result.citations().hasInvalid());
    }

    private static RagChat buildChat(ChatModel model) {
        InMemoryVectorStore store = new InMemoryVectorStore(new HashingEmbedder(256));
        DocumentChunker chunker = new DocumentChunker(80, 15);
        for (Document document : SampleDocuments.load()) {
            store.addAll(chunker.chunk(document));
        }
        RagRetriever retriever = new RagRetriever(store, new KeywordReranker());
        return new RagChat(model, retriever, PROMPT_BUILDER, "你是资料问答助手。");
    }

    private static ChatResponse answer(String content) {
        Message message = Message.assistant(content, null);
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, message, "stop")), null);
    }
}
