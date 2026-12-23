package com.example.agent.core.plan;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 解析模型返回的 JSON 对象：容忍 Markdown 代码块包裹，并截取首尾花括号之间的内容。
 */
final class JsonReplies {

    private static final String FENCE = "`".repeat(3);

    private JsonReplies() {
    }

    static JsonNode parseObject(ObjectMapper mapper, String content) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("模型输出为空");
        }
        String text = content.trim();
        if (text.startsWith(FENCE)) {
            int firstBreak = text.indexOf('\n');
            if (firstBreak >= 0) {
                text = text.substring(firstBreak + 1);
            }
            if (text.endsWith(FENCE)) {
                text = text.substring(0, text.length() - FENCE.length());
            }
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("模型输出中没有 JSON 对象");
        }
        try {
            JsonNode node = mapper.readTree(text.substring(start, end + 1));
            if (node == null || !node.isObject()) {
                throw new IllegalArgumentException("模型输出不是 JSON 对象");
            }
            return node;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("模型输出不是合法 JSON: " + e.getOriginalMessage(), e);
        }
    }
}
