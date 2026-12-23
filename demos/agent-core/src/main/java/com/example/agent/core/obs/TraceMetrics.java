package com.example.agent.core.obs;

import java.util.List;

/**
 * 从 Span 列表汇总调用次数、token、错误与估算成本（USD）。
 * 单价必须来自团队配置，不能把某个供应商的实时价格写死在代码里。
 */
public final class TraceMetrics {

    private TraceMetrics() {
    }

    public static Summary summarize(List<TraceSpan> spans) {
        List<TraceSpan> safe = spans == null ? List.of() : spans;
        int errors = 0;
        int modelCalls = 0;
        int toolCalls = 0;
        long inputTokens = 0;
        long outputTokens = 0;
        long totalDurationNanos = 0;
        for (TraceSpan span : safe) {
            if (span == null) {
                continue;
            }
            totalDurationNanos += span.durationNanos();
            if (span.isError()) {
                errors++;
            }
            switch (span.kind()) {
                case CHAT -> {
                    modelCalls++;
                    inputTokens += longAttribute(span, GenAiSemconv.USAGE_INPUT_TOKENS);
                    outputTokens += longAttribute(span, GenAiSemconv.USAGE_OUTPUT_TOKENS);
                }
                case TOOL -> toolCalls++;
                default -> {
                    // AGENT / RETRIEVAL 不计入模型/工具调用次数
                }
            }
        }
        return new Summary(safe.size(), errors, modelCalls, toolCalls,
                inputTokens, outputTokens, totalDurationNanos);
    }

    private static long longAttribute(TraceSpan span, String key) {
        Object value = span.attributes().get(key);
        return value instanceof Number number ? number.longValue() : 0L;
    }

    public record Summary(int spanCount, int errorCount, int modelCalls, int toolCalls,
                          long inputTokens, long outputTokens, long totalSpanDurationNanos) {

        public Summary {
            if (spanCount < 0 || errorCount < 0 || modelCalls < 0 || toolCalls < 0
                    || inputTokens < 0 || outputTokens < 0 || totalSpanDurationNanos < 0) {
                throw new IllegalArgumentException("汇总指标不能为负数");
            }
        }

        public long totalTokens() {
            return inputTokens + outputTokens;
        }

        public long totalSpanDurationMillis() {
            return totalSpanDurationNanos / 1_000_000;
        }

        /** 估算成本（USD）：tokens × 每百万 token 单价 / 1,000,000。 */
        public double estimatedCostUsd(double inputUsdPerMillion,
                                       double outputUsdPerMillion) {
            if (inputUsdPerMillion < 0 || outputUsdPerMillion < 0) {
                throw new IllegalArgumentException("token 单价不能为负数");
            }
            return (inputTokens * inputUsdPerMillion
                    + outputTokens * outputUsdPerMillion) / 1_000_000.0;
        }
    }
}
