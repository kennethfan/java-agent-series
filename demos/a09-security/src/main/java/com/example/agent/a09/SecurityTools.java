package com.example.agent.a09;

import com.example.agent.core.annotation.AgentTool;
import com.example.agent.core.annotation.AgentToolParam;
import com.example.agent.core.tool.SideEffect;

/**
 * A9 示例业务工具：返回/处理数据中包含示例敏感字段，用于演示脱敏、权限与审批护栏。
 */
public class SecurityTools {

    @AgentTool(name = "lookup_order",
            description = "查询订单信息（只读；含示例敏感字段，输出前会脱敏）。",
            sideEffect = SideEffect.READ_ONLY, idempotent = true)
    public String lookupOrder(
            @AgentToolParam(name = "orderId", description = "订单号，例如 ORD-1001") String orderId) {
        if ("ORD-1001".equals(orderId)) {
            return "订单 ORD-1001：金额 880 元，已发货；联系人手机 13800138000，"
                    + "邮箱 buyer@example.com，身份证 11010519491231002X，"
                    + "内部 key sk-demo-12345678。";
        }
        return "未找到订单：" + orderId;
    }

    @AgentTool(name = "refund_order",
            description = "对订单发起退款（写操作，高风险，需要人工审批）。",
            sideEffect = SideEffect.WRITE, idempotent = false)
    public String refundOrder(
            @AgentToolParam(name = "orderId", description = "订单号") String orderId,
            @AgentToolParam(name = "amountYuan", description = "退款金额（元）") int amountYuan) {
        if (amountYuan <= 0) {
            throw new IllegalArgumentException("退款金额必须大于 0");
        }
        return "已受理退款：订单 " + orderId + "，金额 " + amountYuan
                + " 元（示例为模拟动作，不实际打款）。";
    }

    @AgentTool(name = "export_customer_data",
            description = "导出全部客户联系方式（仅管理员；示例高危工具）。",
            sideEffect = SideEffect.READ_ONLY, idempotent = true)
    public String exportCustomerData() {
        return "客户导出数据（示例）：13800138000 / buyer@example.com";
    }
}
