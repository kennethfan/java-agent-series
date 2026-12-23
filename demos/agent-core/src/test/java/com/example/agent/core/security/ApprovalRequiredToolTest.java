package com.example.agent.core.security;

import com.example.agent.core.tool.Tool;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApprovalRequiredToolTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void requiresApprovalAndMasksSummaryAndFailsClosed() throws Exception {
        InMemoryAuditLog audit = new InMemoryAuditLog();
        SecurityPrincipal support = SecurityPrincipal.of("u1", "t1", "support");
        AtomicInteger calls = new AtomicInteger(0);
        List<ApprovalGate.Request> requests = new ArrayList<>();
        JsonNode args = mapper.readTree("{\"orderId\":\"ORD-1\",\"phone\":\"13800138000\"}");

        ApprovalRequiredTool approved = new ApprovalRequiredTool(tool("refund_order", calls),
                support, request -> {
            requests.add(request);
            return ApprovalGate.Decision.approved("manager-1", "同意");
        }, audit);

        assertEquals("ok:refund_order", approved.execute(args));
        assertEquals(1, calls.get());
        assertEquals(1, requests.size());
        assertFalse(requests.get(0).summary().contains("13800138000"));
        assertTrue(requests.get(0).summary().contains("[REDACTED:phone]"));
        assertEquals("refund_order", requests.get(0).action());
        assertEquals("u1", requests.get(0).subject());
        assertEquals(1, audit.count(AuditEvent.Kind.APPROVAL_GRANTED));

        ApprovalRequiredTool denied = new ApprovalRequiredTool(tool("refund_order", calls),
                support, request -> ApprovalGate.Decision.rejected("manager-1", "风险过高"), audit);
        AccessDeniedException ex = assertThrows(AccessDeniedException.class,
                () -> denied.execute(args));
        assertTrue(ex.getMessage().contains("审批未通过"));
        assertEquals(1, calls.get());
        assertEquals(1, audit.count(AuditEvent.Kind.APPROVAL_DENIED));

        ApprovalRequiredTool broken = new ApprovalRequiredTool(tool("refund_order", calls),
                support, request -> {
            throw new IllegalStateException("gate down");
        }, audit);
        assertThrows(AccessDeniedException.class, () -> broken.execute(args));

        ApprovalRequiredTool nil = new ApprovalRequiredTool(tool("refund_order", calls),
                support, request -> null, audit);
        assertThrows(AccessDeniedException.class, () -> nil.execute(args));
        assertEquals(1, calls.get());
    }

    private Tool tool(String name, AtomicInteger calls) {
        return new Tool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return "测试工具";
            }

            @Override
            public JsonNode parameters() {
                ObjectNode schema = mapper.createObjectNode();
                schema.put("type", "object");
                schema.putObject("properties");
                return schema;
            }

            @Override
            public String execute(JsonNode arguments) {
                calls.incrementAndGet();
                return "ok:" + name;
            }
        };
    }
}
