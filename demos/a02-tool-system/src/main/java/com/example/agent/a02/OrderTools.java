package com.example.agent.a02;

import com.example.agent.core.annotation.AgentTool;
import com.example.agent.core.annotation.AgentToolParam;
import com.example.agent.core.tool.SideEffect;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 演示用的订单工具集：查询 / 计算退款是只读工具，取消订单是写工具。
 */
public class OrderTools {

    public enum RefundReason {
        CUSTOMER_REQUEST,
        DAMAGED,
        LATE_DELIVERY
    }

    private final Map<String, Order> orders = new LinkedHashMap<>();

    public OrderTools() {
        orders.put("A1001", new Order("A1001", "PAID", new BigDecimal("199.00")));
        orders.put("A1002", new Order("A1002", "SHIPPED", new BigDecimal("89.00")));
        orders.put("A1003", new Order("A1003", "CANCELLED", new BigDecimal("0.00")));
    }

    @AgentTool(name = "get_order_status",
            description = "按订单号查询订单状态与金额。只读，可重复调用。",
            sideEffect = SideEffect.READ_ONLY, idempotent = true)
    public OrderStatus getOrderStatus(
            @AgentToolParam(name = "order_id", description = "订单号，例如 A1001") String orderId) {
        Order order = requireOrder(orderId);
        return new OrderStatus(order.orderId, order.status, order.amount);
    }

    @AgentTool(name = "calculate_refund",
            description = "按订单号和退款原因计算可退款金额，不会真正退款。只读，可重复调用。",
            sideEffect = SideEffect.READ_ONLY, idempotent = true)
    public RefundQuote calculateRefund(
            @AgentToolParam(name = "order_id", description = "订单号，例如 A1001") String orderId,
            @AgentToolParam(name = "reason",
                    description = "退款原因：CUSTOMER_REQUEST / DAMAGED / LATE_DELIVERY；不传按 UNSPECIFIED 处理",
                    required = false) RefundReason reason) {
        Order order = requireOrder(orderId);
        BigDecimal refundable = "CANCELLED".equals(order.status) ? BigDecimal.ZERO : order.amount;
        return new RefundQuote(order.orderId, refundable, reason == null ? "UNSPECIFIED" : reason.name());
    }

    @AgentTool(name = "cancel_order",
            description = "取消订单。写操作，会修改订单状态，不能自动重试，调用前必须得到用户明确确认。",
            sideEffect = SideEffect.WRITE, idempotent = false)
    public String cancelOrder(
            @AgentToolParam(name = "order_id", description = "订单号，例如 A1001") String orderId,
            @AgentToolParam(name = "reason", description = "取消原因，例如 用户主动取消") String reason) {
        Order order = requireOrder(orderId);
        if ("CANCELLED".equals(order.status)) {
            return "订单 " + orderId + " 已是取消状态";
        }
        if ("SHIPPED".equals(order.status)) {
            throw new IllegalStateException("订单已发货，不能取消");
        }
        order.status = "CANCELLED";
        return "订单 " + orderId + " 已取消，原因：" + reason;
    }

    private Order requireOrder(String orderId) {
        Order order = orders.get(orderId);
        if (order == null) {
            throw new IllegalArgumentException("订单不存在: " + orderId);
        }
        return order;
    }

    public record OrderStatus(String orderId, String status, BigDecimal amount) {
    }

    public record RefundQuote(String orderId, BigDecimal refundableAmount, String reason) {
    }

    private static final class Order {
        final String orderId;
        String status;
        final BigDecimal amount;

        Order(String orderId, String status, BigDecimal amount) {
            this.orderId = orderId;
            this.status = status;
            this.amount = amount;
        }
    }
}
