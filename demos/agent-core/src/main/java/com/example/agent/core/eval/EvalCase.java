package com.example.agent.core.eval;

import java.util.List;

/**
 * 一个评测用例：输入 + 期望的工具轨迹/关键词 + 参考答案。
 * referenceAnswer 为空表示仅做规则检查或由裁判按“是否完成任务”判断。
 */
public record EvalCase(String id, String input, List<String> expectedTools,
                       List<String> requiredKeywords, List<String> forbiddenKeywords,
                       String referenceAnswer) {

    public EvalCase {
        requireText(id, "id");
        requireText(input, "input");
        expectedTools = textList(expectedTools, "expectedTools");
        requiredKeywords = textList(requiredKeywords, "requiredKeywords");
        forbiddenKeywords = textList(forbiddenKeywords, "forbiddenKeywords");
        referenceAnswer = referenceAnswer == null ? "" : referenceAnswer.trim();
    }

    public static EvalCase of(String id, String input, List<String> expectedTools,
                              List<String> requiredKeywords, List<String> forbiddenKeywords,
                              String referenceAnswer) {
        return new EvalCase(id, input, expectedTools, requiredKeywords, forbiddenKeywords,
                referenceAnswer);
    }

    private static List<String> textList(List<String> values, String field) {
        if (values == null) {
            return List.of();
        }
        for (String value : values) {
            requireText(value, field);
        }
        return List.copyOf(values);
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
