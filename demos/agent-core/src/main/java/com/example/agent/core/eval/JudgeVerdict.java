package com.example.agent.core.eval;

/**
 * 语义裁判给出的判定：是否通过、0~1 分数与理由。
 */
public record JudgeVerdict(boolean passed, double score, String reasoning) {

    public JudgeVerdict {
        if (Double.isNaN(score) || score < 0.0 || score > 1.0) {
            throw new IllegalArgumentException("score 必须在 0..1 之间");
        }
        if (reasoning == null || reasoning.isBlank()) {
            throw new IllegalArgumentException("reasoning 不能为空");
        }
    }
}
