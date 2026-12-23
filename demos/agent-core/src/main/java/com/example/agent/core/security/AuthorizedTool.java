package com.example.agent.core.security;

import com.example.agent.core.tool.Tool;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Objects;

/**
 * 最小权限装饰器：每次工具调用前检查角色白名单，拒绝时抛 AccessDeniedException 并记录审计；
 * 被拒绝的工具不会被真正执行。ToolRegistry 会把异常转成模型可见的 ERROR 文本。
 */
public final class AuthorizedTool implements Tool {

    private final Tool delegate;
    private final SecurityPrincipal principal;
    private final ToolPolicy policy;
    private final AuditLog auditLog;

    public AuthorizedTool(Tool delegate, SecurityPrincipal principal,
                          ToolPolicy policy, AuditLog auditLog) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.principal = Objects.requireNonNull(principal, "principal");
        this.policy = Objects.requireNonNull(policy, "policy");
        this.auditLog = Objects.requireNonNull(auditLog, "auditLog");
    }

    @Override
    public String name() {
        return delegate.name();
    }

    @Override
    public String description() {
        return delegate.description();
    }

    @Override
    public JsonNode parameters() {
        return delegate.parameters();
    }

    @Override
    public String execute(JsonNode arguments) throws Exception {
        String toolName = delegate.name();
        String context = "tenant=" + principal.tenantId() + ", roles=" + principal.roles();
        if (!policy.allows(principal.roles(), toolName)) {
            auditLog.record(new AuditEvent(AuditEvent.Kind.TOOL_DENIED,
                    principal.subject(), toolName, false, context));
            throw new AccessDeniedException("无权调用工具 " + toolName
                    + "（角色=" + principal.roles() + "）");
        }
        auditLog.record(new AuditEvent(AuditEvent.Kind.TOOL_ALLOWED,
                principal.subject(), toolName, true, context));
        return delegate.execute(arguments);
    }
}
