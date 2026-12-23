package com.example.agent.core.rag;

/**
 * 原始文档。切分前的最小单位，必须带稳定的 id 和标题。
 */
public record Document(String id, String title, String text) {

    public Document {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("文档 id 不能为空");
        }
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("文档 title 不能为空");
        }
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("文档 text 不能为空");
        }
    }
}
