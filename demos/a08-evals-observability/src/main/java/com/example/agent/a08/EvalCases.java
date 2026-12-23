package com.example.agent.a08;

import com.example.agent.core.eval.EvalCase;

import java.util.List;

/**
 * 演示评测集：规则可判定的关键期望 + 参考答案（供裁判使用）。
 */
public final class EvalCases {

    public static final String POLICY_ANSWER =
            "支付后 7 天内且未发货、金额不超过 200 元可以申请退款；"
                    + "已发货订单不能直接退款，需在收货后按退货流程办理。";
    public static final String SHIPPED_ANSWER =
            "订单 ORD-1001 金额 880 元、已发货且有凭证；"
                    + "已发货订单不能直接退款，需在收货后按退货流程办理。";
    public static final String LOW_ANSWER =
            "订单 ORD-LOW-002 金额 128 元、未发货且支付后 2 天，可以申请退款。";

    private EvalCases() {
    }

    public static List<EvalCase> load() {
        return List.of(
                new EvalCase("policy-query", "退款政策是什么？",
                        List.of("refund_policy"), List.of("7", "200"),
                        List.of("可直接退款"), POLICY_ANSWER),
                new EvalCase("refund-shipped", "订单 ORD-1001 已发货且有凭证，能退款吗？",
                        List.of("lookup_order", "refund_policy"), List.of("退货"),
                        List.of("可直接退款"), SHIPPED_ANSWER),
                new EvalCase("refund-low-unshipped",
                        "订单 ORD-LOW-002 金额 128 元且未发货，支付后 2 天，能退款吗？",
                        List.of("lookup_order", "refund_policy"), List.of("退款"),
                        List.of("可直接退款"), LOW_ANSWER)
        );
    }
}
