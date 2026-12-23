package com.example.agent.core.security;

import com.example.agent.core.tool.Tool;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthorizedToolTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void allowsAuthorizedRoleAndDeniesOthersWithAudit() throws Exception {
        InMemoryAuditLog audit = new InMemoryAuditLog();
        ToolPolicy policy = ToolPolicy.builder().allow("support", "lookup_order").build();
        SecurityPrincipal support = SecurityPrincipal.of("u1", "t1", "support");
        AtomicInteger calls = new AtomicInteger(0);

        Tool allowed = new AuthorizedTool(tool("lookup_order", calls), support, policy, audit);
        assertEquals("ok:lookup_order", allowed.execute(mapper.readTree("{}")));
        assertEquals(1, calls.get());
        assertEquals(1, audit.count(AuditEvent.Kind.TOOL_ALLOWED));

        Tool denied = new AuthorizedTool(tool("export_customer_data", calls), support, policy, audit);
        AccessDeniedException ex = assertThrows(AccessDeniedException.class,
                () -> denied.execute(mapper.readTree("{}")));
        assertTrue(ex.getMessage().contains("无权调用工具 export_customer_data"));
        assertEquals(1, calls.get());
        assertEquals(1, audit.count(AuditEvent.Kind.TOOL_DENIED));

        AuditEvent event = audit.events(AuditEvent.Kind.TOOL_DENIED).get(0);
        assertFalse(event.allowed());
        assertEquals("u1", event.subject());
        assertTrue(event.detail().contains("tenant=t1"));
        assertTrue(event.detail().contains("support"));

        assertFalse(policy.allows(Set.of("guest"), "lookup_order"));
        assertFalse(policy.allows(Set.of(), "lookup_order"));
        assertFalse(policy.allows(Set.of("support"), null));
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
