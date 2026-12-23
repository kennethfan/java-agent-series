package com.example.agent.core.security;

/**
 * 权限/审批策略拒绝操作时抛出。经 ToolRegistry 执行时会转为模型可见的 ERROR 文本，
 * 业务状态不会进入被保护的工具。
 */
public class AccessDeniedException extends RuntimeException {

    public AccessDeniedException(String message) {
        super(message);
    }
}
