package com.example.agent.core.security;

/**
 * 安全审计事件：谁对什么动作申请/获得了什么结果，为什么。
 */
public record AuditEvent(Kind kind, String subject, String action, boolean allowed, String detail) {

    public enum Kind {
        TOOL_ALLOWED, TOOL_DENIED, APPROVAL_GRANTED, APPROVAL_DENIED
    }

    public AuditEvent {
        if (kind == null) {
            throw new IllegalArgumentException("kind 不能为空");
        }
        requireText(subject, "subject");
        requireText(action, "action");
        detail = detail == null ? "" : detail;
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
