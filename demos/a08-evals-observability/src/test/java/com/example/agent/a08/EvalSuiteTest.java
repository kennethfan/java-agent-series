package com.example.agent.a08;

import com.example.agent.core.eval.AgentRunOutput;
import com.example.agent.core.eval.EvalHarness;
import com.example.agent.core.eval.EvalReport;
import com.example.agent.core.eval.RuleEvaluator;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EvalSuiteTest {

    private final EvalHarness harness = new EvalHarness(input -> switch (input) {
        case "退款政策是什么？" ->
                AgentRunOutput.of(EvalCases.POLICY_ANSWER, List.of("refund_policy"));
        case "订单 ORD-1001 已发货且有凭证，能退款吗？" ->
                AgentRunOutput.of(EvalCases.SHIPPED_ANSWER,
                        List.of("lookup_order", "refund_policy"));
        case "订单 ORD-LOW-002 金额 128 元且未发货，支付后 2 天，能退款吗？" ->
                AgentRunOutput.of(EvalCases.LOW_ANSWER,
                        List.of("lookup_order", "refund_policy"));
        default -> throw new IllegalStateException("未准备输入的假目标: " + input);
    }, new RuleEvaluator());

    @TestFactory
    Stream<DynamicTest> eachEvalCasePassesRules() {
        EvalReport report = harness.run(EvalCases.load());
        return report.results().stream().map(result ->
                DynamicTest.dynamicTest(result.caseId(), () -> {
                    assertTrue(result.passed(), () -> result.ruleChecks().toString());
                    assertEquals(null, result.error());
                    assertFalse(result.ruleChecks().stream().anyMatch(check -> !check.passed()));
                }));
    }

    @Test
    void passRateMeetsGate() {
        EvalReport report = harness.run(EvalCases.load());
        assertEquals(3, report.total());
        assertEquals(1.0, report.passRate(), 1e-9);
        assertTrue(report.failures().isEmpty());
    }
}
