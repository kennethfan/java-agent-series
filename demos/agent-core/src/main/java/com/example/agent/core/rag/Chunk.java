package com.example.agent.core.rag;

/**
 * 文档切片：保留文档 id、标题、块序号与原文偏移，便于引用溯源。
 */
public record Chunk(String id, String documentId, String title, int index,
                    String text, int startOffset, int endOffset) {

    public Chunk {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("chunk id 不能为空");
        }
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("chunk text 不能为空");
        }
        if (index < 0 || startOffset < 0 || endOffset < startOffset) {
            throw new IllegalArgumentException("chunk 位置信息非法");
        }
    }

    /** 给模型和用户看的来源标签。 */
    public String sourceLabel() {
        return title + "（" + id + "）";
    }
}
