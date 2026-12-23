package com.example.agent.core.eval;

import com.example.agent.core.obs.TraceMetrics;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 评测运行器：逐用例执行目标 → 规则检查 → 可选语义裁判 → 汇总报告。
 * 单个用例的目标异常/评测异常会被记录为该用例失败，不中断整批评测。
 */
public final class EvalHarness {

    private final EvalTarget target;
    private final RuleEvaluator ruleEvaluator;
    private final AnswerJudge judge;

    public EvalHarness(EvalTarget target, RuleEvaluator ruleEvaluator) {
        this(target, ruleEvaluator, null);
    }

    public EvalHarness(EvalTarget target, RuleEvaluator ruleEvaluator, AnswerJudge judge) {
        this.target = Objects.requireNonNull(target, "target");
        this.ruleEvaluator = Objects.requireNonNull(ruleEvaluator, "ruleEvaluator");
        this.judge = judge;
    }

    public EvalReport run(List<EvalCase> cases) {
        Objects.requireNonNull(cases, "cases");
        List<EvalResult> results = new ArrayList<>(cases.size());
        for (EvalCase evalCase : cases) {
            if (evalCase == null) {
                throw new IllegalArgumentException("cases 不能包含 null");
            }
            results.add(runCase(evalCase));
        }
        return new EvalReport(results);
    }

    private EvalResult runCase(EvalCase evalCase) {
        long start = System.nanoTime();
        AgentRunOutput output;
        try {
            output = target.run(evalCase.input());
            if (output == null) {
                throw new IllegalStateException("EvalTarget 返回 null");
            }
        } catch (RuntimeException e) {
            long latency = elapsedMillis(start);
            return new EvalResult(evalCase.id(), false, null, List.of(), null, latency,
                    TraceMetrics.summarize(List.of()), messageOf(e));
        }
        long latency = elapsedMillis(start);
        try {
            List<RuleCheckResult> checks = ruleEvaluator.evaluate(evalCase, output);
            JudgeVerdict verdict = judge == null ? null : judge.judge(evalCase, output);
            boolean rulesPassed = checks.stream().allMatch(RuleCheckResult::passed);
            boolean judgePassed = verdict == null || verdict.passed();
            return new EvalResult(evalCase.id(), rulesPassed && judgePassed, output, checks,
                    verdict, latency, TraceMetrics.summarize(output.spans()), null);
        } catch (RuntimeException e) {
            return new EvalResult(evalCase.id(), false, output, List.of(), null, latency,
                    TraceMetrics.summarize(output.spans()), "评测过程异常: " + messageOf(e));
        }
    }

    private static long elapsedMillis(long startNanos) {
        return Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000);
    }

    private static String messageOf(RuntimeException e) {
        String message = e.getMessage();
        return (message == null || message.isBlank()) ? e.getClass().getSimpleName() : message;
    }
}
