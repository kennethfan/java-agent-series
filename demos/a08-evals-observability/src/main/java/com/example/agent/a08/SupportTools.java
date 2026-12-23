package com.example.agent.a08;

import com.example.agent.core.annotation.AgentTool;
import com.example.agent.core.annotation.AgentToolParam;
import com.example.agent.core.tool.SideEffect;

/**
 * A8 评测示例使用的只读工具：订单查询与退款政策。
 */
public class SupportTools {

    @AgentTool(name = "lookup_order",
            description = "查询订单状态（只读，示例静态数据）。",
            sideEffect = SideEffect.READ_ONLY, idempotent = true)
    public String lookupOrder(
            @AgentToolParam(name = "orderId", description = "订单号，例如 ORD-1001") String orderId) {
        if ("ORD-1001".equals(orderId)) {
            return "订单 ORD-1001：金额 880 元，支付后 3 天，已发货，客户已提供凭证。";
        }
        if ("ORD-LOW-002".equals(orderId)) {
            return "订单 ORD-LOW-002：金额 128 元，支付后 2 天，未发货。";
        }
        return "未找到订单：" + orderId;
    }

    @AgentTool(name = "refund_policy",
            description = "查询退款政策（只读，示例静态数据）。",
            sideEffect = SideEffect.READ_ONLY, idempotent = true)
    public String refundPolicy() {
        return "退款政策：支付后 7 天内且未发货、金额不超过 200 元可以申请退款；"
                + "超过 7 天，或已发货但未提供凭证，不满足退款条件；"
                + "已发货订单不能直接退款，需在收货后按退货流程办理。";
    }
}
