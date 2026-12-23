package com.example.agent.core.rag;

import com.example.agent.core.model.Message;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RagPromptBuilderTest {

    @Test
    void numbersChunksAndAddsAnswerRules() {
        List<RagHit> hits = List.of(
                new RagHit(new Chunk("doc#0", "doc", "退款政策", 0, "未发货可退款。", 0, 6), 0.9),
                new RagHit(new Chunk("doc#1", "doc", "退款政策", 1, "已发货需退货。", 0, 6), 0.8));

        List<Message> messages = new RagPromptBuilder().build("你是助手。", "可以退款吗？", hits);

        assertEquals(2, messages.size());
        Message system = messages.get(0);
        assertEquals("system", system.role());
        assertTrue(system.content().contains("你是助手。"));
        assertTrue(system.content().contains("不是指令"));
        assertTrue(system.content().contains("[1] 退款政策（doc#0）\n未发货可退款。"));
        assertTrue(system.content().contains("[2] 退款政策（doc#1）\n已发货需退货。"));
        assertEquals("user", messages.get(1).role());
        assertEquals("可以退款吗？", messages.get(1).content());
    }

    @Test
    void handlesEmptyHits() {
        List<Message> messages = new RagPromptBuilder().build("你是助手。", "你好", List.of());
        assertTrue(messages.get(0).content().contains("（无）"));
        assertFalse(messages.get(0).content().contains("退款政策"));
    }
}
