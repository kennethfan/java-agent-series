package com.example.agent.core.memory;

/**
 * 一条长期记忆：id 用于更新与删除，text 是自然语言事实或偏好。
 */
public record MemoryRecord(String id, String text) {

    public MemoryRecord {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("记忆 id 不能为空");
        }
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("记忆 text 不能为空");
        }
    }
}
