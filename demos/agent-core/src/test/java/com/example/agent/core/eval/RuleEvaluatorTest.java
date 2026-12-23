package com.example.agent.core.eval;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleEvaluatorTest {

    private final RuleEvaluator evaluator = new RuleEvaluator();
    private final EvalCase evalCase = EvalCase.of("c1", "问题",
            List.of("lookup_order", "refund_policy"), List.of("退货"),
            List.of("可直接退款"), "参考");

    @Test
    void passesWhenToolsAndKeywordsMatch() {
        List<RuleCheckResult> checks = evaluator.evaluate(evalCase,
                AgentRunOutput.of("已发货订单需在收货后走退货流程。",
                        List.of("lookup_order", "refund_policy")));

        assertEquals(3, checks.size());
        assertTrue(checks.stream().allMatch(RuleCheckResult::passed));
    }

    @Test
    void reportsToolOrderKeywordAndForbiddenFailures() {
        List<RuleCheckResult> checks = evaluator.evaluate(evalCase,
                AgentRunOutput.of("可直接退款", List.of("refund_policy", "lookup_order")));

        assertEquals(3, checks.size());
        assertTrue(checks.stream().allMatch(check -> !check.passed()));
        assertTrue(checks.get(0).detail().contains("期望"));
        assertTrue(checks.get(1).name().equals("keyword.required:退货"));
        assertTrue(checks.get(2).name().equals("keyword.forbidden:可直接退款"));

        EvalCase empty = EvalCase.of("c2", "问题", List.of(), List.of(), List.of(), "");
        List<RuleCheckResult> none = evaluator.evaluate(empty, AgentRunOutput.of("随便", List.of()));
        assertEquals(1, none.size());
        assertEquals("no-rules", none.get(0).name());
        assertTrue(none.get(0).passed());
    }
}
