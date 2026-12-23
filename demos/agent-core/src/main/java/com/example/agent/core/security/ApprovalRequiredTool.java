package com.example.agent.core.security;

import com.example.agent.core.tool.Tool;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 人工审批装饰器：执行前向 ApprovalGate 申请审批，只有明确批准才调用 delegate。
 * 审批异常/返回空/未批准都按拒绝处理（fail-closed）；摘要先脱敏再交给审批门。
 */
public final class ApprovalRequiredTool implements Tool {

    private static final AtomicLong SEQUENCE = new AtomicLong();
    private static final int MAX_SUMMARY_CHARS = 300;

    private final Tool delegate;
    private final SecurityPrincipal principal;
    private final ApprovalGate gate;
    private final AuditLog auditLog;
    private final SensitiveDataMasker masker = new SensitiveDataMasker();

    public ApprovalRequiredTool(Tool delegate, SecurityPrincipal principal,
                                ApprovalGate gate, AuditLog auditLog) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.principal = Objects.requireNonNull(principal, "principal");
        this.gate = Objects.requireNonNull(gate, "gate");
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
        String action = delegate.name();
        String rawArgs = arguments == null ? "null" : arguments.toString();
        String summary = abbreviate(masker.mask("tool=" + action + ", args=" + rawArgs),
                MAX_SUMMARY_CHARS);
        ApprovalGate.Request request = new ApprovalGate.Request(
                "approval-" + SEQUENCE.incrementAndGet(), principal.subject(), action, summary);

        ApprovalGate.Decision decision;
        try {
            decision = gate.request(request);
        } catch (RuntimeException e) {
            decision = ApprovalGate.Decision.rejected("approval-gate",
                    "审批调用异常: " + messageOf(e));
        }
        if (decision == null) {
            decision = ApprovalGate.Decision.rejected("approval-gate", "审批返回空结果");
        }
        if (!decision.approved()) {
            auditLog.record(new AuditEvent(AuditEvent.Kind.APPROVAL_DENIED,
                    principal.subject(), action, false,
                    "requestId=" + request.requestId() + ", approver=" + decision.approver()
                            + ", comment=" + decision.comment()));
            throw new AccessDeniedException("审批未通过（" + request.requestId() + "）: "
                    + decision.comment());
        }
        auditLog.record(new AuditEvent(AuditEvent.Kind.APPROVAL_GRANTED,
                principal.subject(), action, true,
                "requestId=" + request.requestId() + ", approver=" + decision.approver()));
        return delegate.execute(arguments);
    }

    private static String abbreviate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max) + "...";
    }

    private static String messageOf(RuntimeException e) {
        String message = e.getMessage();
        return (message == null || message.isBlank()) ? e.getClass().getSimpleName() : message;
    }
}
