package com.example.agent.core.eval;

/**
 * 单条规则检查的结果，便于报告里定位哪项规则失败。
 */
public record RuleCheckResult(String name, boolean passed, String detail) {

    public RuleCheckResult {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("name 不能为空");
        }
        detail = detail == null ? "" : detail;
    }
}
