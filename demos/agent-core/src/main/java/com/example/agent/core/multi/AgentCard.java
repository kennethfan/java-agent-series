package com.example.agent.core.multi;

import java.util.List;

/**
 * Agent 卡片：对外暴露身份、能力说明与技能标签，用于发现与路由。
 * 不包含模型的私有系统提示词、工具实现等内部细节。
 */
public record AgentCard(String id, String name, String description, List<String> skills) {

    public AgentCard {
        requireText(id, "id");
        requireText(name, "name");
        requireText(description, "description");
        if (skills == null) {
            throw new IllegalArgumentException("skills 不能为 null");
        }
        for (String skill : skills) {
            requireText(skill, "skill");
        }
        skills = List.copyOf(skills);
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
