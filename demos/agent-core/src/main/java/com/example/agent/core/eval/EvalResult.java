package com.example.agent.core.eval;

import com.example.agent.core.obs.TraceMetrics;

import java.util.List;

/**
 * 单个用例的评测结果：规则检查、裁判判定、墙钟延迟、Span 汇总指标与可选错误。
 */
public record EvalResult(String caseId, boolean passed, AgentRunOutput output,
                         List<RuleCheckResult> ruleChecks, JudgeVerdict judgeVerdict,
                         long latencyMillis, TraceMetrics.Summary metrics, String error) {

    public EvalResult {
        if (caseId == null || caseId.isBlank()) {
            throw new IllegalArgumentException("caseId 不能为空");
        }
        if (latencyMillis < 0) {
            throw new IllegalArgumentException("latencyMillis 不能为负数");
        }
        ruleChecks = ruleChecks == null ? List.of() : List.copyOf(ruleChecks);
        metrics = metrics == null ? TraceMetrics.summarize(List.of()) : metrics;
        if (error != null && error.isBlank()) {
            error = null;
        }
        if (passed && (error != null || output == null)) {
            throw new IllegalArgumentException("passed 的结果必须包含 output 且不能有 error");
        }
    }

    public List<RuleCheckResult> failedRules() {
        return ruleChecks.stream().filter(check -> !check.passed()).toList();
    }
}
