package com.example.agent.core.eval;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EvalHarnessTest {

    @Test
    void runsRulesAndJudgeAndBuildsReport() {
        List<EvalCase> cases = List.of(
                EvalCase.of("ok", "q1", List.of("lookup_order"), List.of("退款"), List.of(), "参考1"),
                EvalCase.of("bad", "q2", List.of("lookup_order"), List.of("退货"), List.of(), "参考2"));
        EvalTarget target = input -> switch (input) {
            case "q1", "q2" -> AgentRunOutput.of("可以退款", List.of("lookup_order"));
            default -> throw new IllegalStateException("未知输入");
        };
        AtomicInteger judgeCalls = new AtomicInteger();
        AnswerJudge judge = (evalCase, output) -> {
            judgeCalls.incrementAndGet();
            boolean pass = output.answer().contains("退款");
            return new JudgeVerdict(pass, pass ? 0.9 : 0.2, pass ? "语义通过" : "语义不符");
        };

        EvalReport report = new EvalHarness(target, new RuleEvaluator(), judge).run(cases);

        assertEquals(2, report.total());
        assertEquals(1, report.passedCount());
        assertEquals(1, report.failedCount());
        assertEquals(0.5, report.passRate(), 1e-9);
        assertEquals(2, judgeCalls.get());
        assertTrue(report.averageLatencyMillis() >= 0.0);
        assertEquals(List.of("bad"), report.failures().stream().map(EvalResult::caseId).toList());

        EvalResult bad = report.results().get(1);
        assertFalse(bad.passed());
        assertTrue(bad.judgeVerdict() != null && bad.judgeVerdict().passed());
        assertTrue(bad.failedRules().stream()
                .anyMatch(check -> check.name().equals("keyword.required:退货")));
    }

    @Test
    void marksTargetExceptionAsFailedCaseAndUsesRulesOnlyWhenJudgeAbsent() {
        EvalCase ok = EvalCase.of("ok", "q", List.of(), List.of("退款"), List.of(), "");
        EvalCase boom = EvalCase.of("boom", "boom", List.of(), List.of(), List.of(), "");
        EvalTarget target = input -> {
            if (input.equals("boom")) {
                throw new IllegalStateException("目标异常");
            }
            return AgentRunOutput.of("可以退款", List.of());
        };

        EvalReport report = new EvalHarness(target, new RuleEvaluator()).run(List.of(ok, boom));

        assertEquals(1, report.passedCount());
        assertEquals(1, report.failedCount());
        EvalResult passed = report.results().get(0);
        assertTrue(passed.passed());
        assertNull(passed.judgeVerdict());

        EvalResult failed = report.results().get(1);
        assertFalse(failed.passed());
        assertEquals("目标异常", failed.error());
        assertNull(failed.output());
        assertNull(failed.judgeVerdict());
    }
}
