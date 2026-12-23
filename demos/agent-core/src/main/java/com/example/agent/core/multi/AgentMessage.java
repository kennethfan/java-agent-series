package com.example.agent.core.multi;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Agent 之间的消息信封：明确发送方、接收方、消息类型、任务关联 id、内容与附加属性。
 * 使用 taskId 关联同一次协作，messageId 便于追踪与幂等去重。
 */
public record AgentMessage(String id, String from, String to, Type type,
                           String taskId, String content, Map<String, String> attributes) {

    public enum Type {
        DELEGATE, HANDOFF, RESULT, ERROR
    }

    public AgentMessage {
        requireText(id, "id");
        requireText(from, "from");
        requireText(to, "to");
        if (type == null) {
            throw new IllegalArgumentException("type 不能为空");
        }
        requireText(taskId, "taskId");
        requireText(content, "content");
        Map<String, String> copy = new LinkedHashMap<>();
        if (attributes != null) {
            for (Map.Entry<String, String> entry : attributes.entrySet()) {
                requireText(entry.getKey(), "attributes key");
                if (entry.getValue() == null) {
                    throw new IllegalArgumentException("attributes value 不能为 null");
                }
                copy.put(entry.getKey(), entry.getValue());
            }
        }
        attributes = Collections.unmodifiableMap(copy);
    }

    public static AgentMessage delegate(String id, String from, String to,
                                        String taskId, String instruction) {
        return new AgentMessage(id, from, to, Type.DELEGATE, taskId, instruction, Map.of());
    }

    public static AgentMessage handoff(String id, String from, String to,
                                       String taskId, String instruction, String reason) {
        Map<String, String> attributes = (reason == null || reason.isBlank())
                ? Map.of() : Map.of("reason", reason);
        return new AgentMessage(id, from, to, Type.HANDOFF, taskId, instruction, attributes);
    }

    public static AgentMessage result(String id, String from, String to,
                                      String taskId, String answer) {
        return new AgentMessage(id, from, to, Type.RESULT, taskId, answer, Map.of());
    }

    public static AgentMessage error(String id, String from, String to,
                                     String taskId, String error) {
        return new AgentMessage(id, from, to, Type.ERROR, taskId, error, Map.of());
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
