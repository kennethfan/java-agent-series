package com.example.agent.core.eval;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 确定性规则检查：工具轨迹必须精确匹配，必需关键词全部出现，禁用关键词全部不出现。
 * 规则检查便宜、可重复；不覆盖语义正确性，语义部分交给裁判或人工。
 */
public final class RuleEvaluator {

    public List<RuleCheckResult> evaluate(EvalCase evalCase, AgentRunOutput output) {
        Objects.requireNonNull(evalCase, "evalCase");
        Objects.requireNonNull(output, "output");
        List<RuleCheckResult> checks = new ArrayList<>();

        if (!evalCase.expectedTools().isEmpty()) {
            boolean ok = evalCase.expectedTools().equals(output.toolSequence());
            checks.add(new RuleCheckResult("tools.exact", ok,
                    ok ? "工具序列匹配: " + output.toolSequence()
                            : "期望 " + evalCase.expectedTools() + "，实际 " + output.toolSequence()));
        }
        for (String keyword : evalCase.requiredKeywords()) {
            boolean ok = output.answer().contains(keyword);
            checks.add(new RuleCheckResult("keyword.required:" + keyword, ok,
                    ok ? "回答包含关键词: " + keyword
                            : "回答缺少必需关键词: " + keyword));
        }
        for (String keyword : evalCase.forbiddenKeywords()) {
            boolean ok = !output.answer().contains(keyword);
            checks.add(new RuleCheckResult("keyword.forbidden:" + keyword, ok,
                    ok ? "回答未包含禁用关键词: " + keyword
                            : "回答出现禁用关键词: " + keyword));
        }
        if (checks.isEmpty()) {
            checks.add(new RuleCheckResult("no-rules", true, "未配置规则，仅依赖裁判评分"));
        }
        return List.copyOf(checks);
    }
}
