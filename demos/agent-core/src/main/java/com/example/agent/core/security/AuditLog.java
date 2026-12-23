package com.example.agent.core.security;

/**
 * 审计日志接口。生产实现应写入不可篡改、可检索的审计存储，并注意脱敏与保留策略。
 */
public interface AuditLog {

    void record(AuditEvent event);
}
