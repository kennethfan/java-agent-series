package com.example.agent.core.eval;

import java.util.List;

/**
 * 一次评测运行的汇总报告。
 */
public record EvalReport(List<EvalResult> results) {

    public EvalReport {
        results = results == null ? List.of() : List.copyOf(results);
    }

    public int total() {
        return results.size();
    }

    public long passedCount() {
        return results.stream().filter(EvalResult::passed).count();
    }

    public long failedCount() {
        return total() - passedCount();
    }

    public double passRate() {
        return total() == 0 ? 0.0 : passedCount() / (double) total();
    }

    public double averageLatencyMillis() {
        return total() == 0 ? 0.0
                : results.stream().mapToLong(EvalResult::latencyMillis).average().orElse(0.0);
    }

    public List<EvalResult> failures() {
        return results.stream().filter(result -> !result.passed()).toList();
    }
}
