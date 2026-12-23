package com.example.agent.core.workflow;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工作流状态：只保存 JSON 友好的简单值，便于断点序列化与跨进程恢复。
 */
public final class WorkflowState {

    private final Map<String, Object> values = new LinkedHashMap<>();

    public WorkflowState() {
    }

    public WorkflowState(Map<String, Object> initial) {
        if (initial != null) {
            initial.forEach(this::put);
        }
    }

    /** value 为 null 时移除该键，避免断点中出现 null 值。 */
    public WorkflowState put(String key, Object value) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("状态键不能为空");
        }
        if (value == null) {
            values.remove(key);
            return this;
        }
        requireJsonFriendly(value);
        values.put(key, value);
        return this;
    }

    public Object get(String key) {
        return values.get(key);
    }

    public boolean contains(String key) {
        return values.containsKey(key);
    }

    public String getString(String key) {
        Object value = values.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof String text) {
            return text;
        }
        throw new IllegalArgumentException("状态键 " + key + " 不是 String");
    }

    public Integer getInt(String key) {
        Object value = values.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        throw new IllegalArgumentException("状态键 " + key + " 不是数字");
    }

    public Boolean getBoolean(String key) {
        Object value = values.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        throw new IllegalArgumentException("状态键 " + key + " 不是 boolean");
    }

    public Map<String, Object> snapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    private static void requireJsonFriendly(Object value) {
        if (value == null || value instanceof String
                || value instanceof Number || value instanceof Boolean) {
            return;
        }
        if (value instanceof List<?> list) {
            for (Object item : list) {
                requireJsonFriendly(item);
            }
            return;
        }
        if (value instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String)) {
                    throw new IllegalArgumentException("Map 的 key 必须是 String");
                }
                requireJsonFriendly(entry.getValue());
            }
            return;
        }
        throw new IllegalArgumentException("状态值必须是 JSON 友好类型: "
                + value.getClass().getName());
    }
}
