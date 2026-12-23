package com.example.agent.core.rag;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DocumentChunkerTest {

    @Test
    void splitsLongTextWithOverlapAndOffsets() {
        String text = "一二三四五六七八九十".repeat(10);
        List<Chunk> chunks = new DocumentChunker(30, 6)
                .chunk(new Document("doc", "测试文档", text));

        assertTrue(chunks.size() > 1);
        for (Chunk chunk : chunks) {
            assertTrue(chunk.text().length() <= 30);
            assertEquals("doc", chunk.documentId());
            assertEquals("测试文档", chunk.title());
        }
        assertEquals(0, chunks.get(0).startOffset());
        assertEquals(text.length(), chunks.get(chunks.size() - 1).endOffset());
        for (int i = 1; i < chunks.size(); i++) {
            assertEquals("doc#" + i, chunks.get(i).id());
            assertTrue(chunks.get(i).startOffset() < chunks.get(i - 1).endOffset(),
                    "相邻块应保留 overlap");
        }
    }

    @Test
    void backsOffToSentenceBoundary() {
        String text = "第一句话内容在这里。第二句话内容在这里。第三句话内容在这里。第四句话内容在这里。";
        List<Chunk> chunks = new DocumentChunker(24, 4)
                .chunk(new Document("d", "记录", text));

        assertTrue(chunks.size() > 1);
        for (int i = 0; i < chunks.size() - 1; i++) {
            assertTrue(chunks.get(i).text().endsWith("。"),
                    "非最后一块应在句号处结束：" + chunks.get(i).text());
        }
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new DocumentChunker(10, 0));
        assertThrows(IllegalArgumentException.class, () -> new DocumentChunker(20, 20));
        assertThrows(IllegalArgumentException.class, () -> new DocumentChunker(20, -1));
    }
}
