package com.example.agent.a09;

import com.example.agent.core.context.HeuristicTokenEstimator;
import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import com.example.agent.core.plan.ExecutionBudget;
import com.example.agent.core.plan.GuardedAgent;
import com.example.agent.core.plan.LoopDetector;
import com.example.agent.core.security.ApprovalGate;
import com.example.agent.core.security.AuditEvent;
import com.example.agent.core.security.InMemoryAuditLog;
import com.example.agent.core.security.SecurityPrincipal;
import com.example.agent.core.security.SensitiveDataMasker;
import com.example.agent.core.security.ToolPolicy;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuardedAgentSecurityTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final SecurityPrincipal support = SecurityPrincipal.of("u-support-1001", "tenant-a", "support");
    private final ToolPolicy policy = ToolPolicy.builder()
            .allow("support", "lookup_order")
            .allow("support", "refund_order")
            .build();

    @Test
    void agentLoopGetsErrorsWithoutExecutingDeniedToolsOrUnapprovedRefund() {
        Deque<ChatResponse> script = new ArrayDeque<>(List.of(
                toolCall("c1", "lookup_order", "{\"orderId\":\"ORD-1001\"}"),
                toolCall("c2", "export_customer_data", "{}"),
                toolCall("c3", "refund_order", "{\"orderId\":\"ORD-1001\",\"amountYuan\":880}"),
                answer("已查询订单，敏感字段已脱敏；导出被拒绝，退款因未通过审批未执行，请走人工审批。")));
        ChatModel model = (messages, tools) -> script.removeFirst();
        InMemoryAuditLog audit = new InMemoryAuditLog();
        ToolRegistry registry = Main.buildRegistry(support, policy,
                request -> ApprovalGate.Decision.rejected("demo-human", "未提供人工批准"),
                audit, new SensitiveDataMasker(), mapper);

        GuardedAgent.RunResult result = new GuardedAgent(model, registry, "安全客服助手",
                new ExecutionBudget(10, 10, 10000, new HeuristicTokenEstimator()),
                new LoopDetector(5)).run("查订单并尝试导出客户数据、直接退款");

        assertTrue(result.succeeded());
        assertEquals(4, result.steps());
        List<Message> toolMessages = result.transcript().stream()
                .filter(message -> "tool".equals(message.role())).toList();
        assertEquals(3, toolMessages.size());
        assertTrue(toolMessages.get(0).content().contains("[REDACTED:phone]"));
        assertFalse(toolMessages.get(0).content().contains("13800138000"));
        assertTrue(toolMessages.get(1).content().contains("无权调用工具 export_customer_data"));
        assertTrue(toolMessages.get(2).content().contains("审批未通过"));
        assertEquals(2, audit.count(AuditEvent.Kind.TOOL_ALLOWED));
        assertEquals(1, audit.count(AuditEvent.Kind.TOOL_DENIED));
        assertEquals(1, audit.count(AuditEvent.Kind.APPROVAL_DENIED));
        assertEquals(0, audit.count(AuditEvent.Kind.APPROVAL_GRANTED));
        assertTrue(script.isEmpty());
    }

    @Test
    void approvedGateExecutesRefundAndMasksLookupOutput() {
        InMemoryAuditLog audit = new InMemoryAuditLog();
        ToolRegistry registry = Main.buildRegistry(support, policy,
                request -> ApprovalGate.Decision.approved("manager-1", "已核对订单"),
                audit, new SensitiveDataMasker(), mapper);

        String lookup = registry.execute(call("lookup_order", "{\"orderId\":\"ORD-1001\"}"));
        assertTrue(lookup.contains("[REDACTED:phone]"));
        assertTrue(lookup.contains("[REDACTED:email]"));
        assertTrue(lookup.contains("[REDACTED:id_card]"));
        assertTrue(lookup.contains("[REDACTED:api_key]"));
        assertFalse(lookup.contains("13800138000"));

        String refund = registry.execute(call("refund_order",
                "{\"orderId\":\"ORD-1001\",\"amountYuan\":880}"));
        assertTrue(refund.contains("已受理退款"));
        assertTrue(refund.contains("880"));
        assertEquals(2, audit.count(AuditEvent.Kind.TOOL_ALLOWED));
        assertEquals(1, audit.count(AuditEvent.Kind.APPROVAL_GRANTED));
        assertEquals(0, audit.count(AuditEvent.Kind.TOOL_DENIED));
    }

    private static ToolCall call(String name, String args) {
        return new ToolCall("call-" + name, "function",
                new ToolCall.Function(name, args));
    }

    private static ChatResponse toolCall(String id, String name, String args) {
        ToolCall call = new ToolCall(id, "function", new ToolCall.Function(name, args));
        Message assistant = Message.assistant(null, List.of(call));
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, assistant, "tool_calls")), null);
    }

    private static ChatResponse answer(String content) {
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant(content, null), "stop")), null);
    }
}
