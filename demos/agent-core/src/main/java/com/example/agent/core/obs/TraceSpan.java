package com.example.agent.core.obs;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 已结束的追踪 Span：名称、类型、起止时间、属性、状态与错误类型。
 * 属性只允许 String / Number / Boolean，便于导出到 OpenTelemetry 或 JSON。
 */
public record TraceSpan(String name, Kind kind, long startNanos, long endNanos,
                        Map<String, Object> attributes, Status status, String errorType) {

    public enum Kind {
        AGENT, CHAT, TOOL, RETRIEVAL
    }

    public enum Status {
        OK, ERROR
    }

    public TraceSpan {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("span name 不能为空");
        }
        if (kind == null || status == null) {
            throw new IllegalArgumentException("kind/status 不能为空");
        }
        if (startNanos < 0 || endNanos < startNanos) {
            throw new IllegalArgumentException("span 时间范围非法");
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        if (attributes != null) {
            for (Map.Entry<String, Object> entry : attributes.entrySet()) {
                if (entry.getKey() == null || entry.getKey().isBlank()) {
                    throw new IllegalArgumentException("属性名不能为空");
                }
                Object value = entry.getValue();
                if (!(value instanceof String || value instanceof Number || value instanceof Boolean)) {
                    throw new IllegalArgumentException("属性值必须是 String/Number/Boolean: " + entry.getKey());
                }
                copy.put(entry.getKey(), value);
            }
        }
        attributes = Collections.unmodifiableMap(copy);
        if (status == Status.ERROR) {
            if (errorType == null || errorType.isBlank()) {
                throw new IllegalArgumentException("ERROR span 必须提供 errorType");
            }
        } else {
            errorType = null;
        }
    }

    public long durationNanos() {
        return endNanos - startNanos;
    }

    public long durationMillis() {
        return durationNanos() / 1_000_000;
    }

    public boolean isError() {
        return status == Status.ERROR;
    }
}
