package com.example.agent.a06;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.workflow.HumanApprovalNode;
import com.example.agent.core.workflow.NodeResult;
import com.example.agent.core.workflow.WorkflowGraph;
import com.example.agent.core.workflow.WorkflowNode;
import com.example.agent.core.workflow.WorkflowState;

import java.util.List;
import java.util.Objects;

/**
 * 售后退款审批工作流：确定性规则优先，只有需要判断的中间路径才用 AI 摘要与人工审批。
 *
 * <pre>
 * validate ──invalid───────────────→ reject
 *    │valid
 *    ↓
 * ruleEvaluate ──days>7 / 已发货无凭证──→ reject
 *    ├──金额<=200 且未发货────────────→ autoApprove
 *    └──其他────────────────────────→ aiReview → humanApproval
 *                                                   ├── approved → refund
 *                                                   └── rejected → reject
 * </pre>
 */
public final class RefundWorkflow {

    public static final String NODE_VALIDATE = "validate";
    public static final String NODE_RULE_EVALUATE = "ruleEvaluate";
    public static final String NODE_AUTO_APPROVE = "autoApprove";
    public static final String NODE_AI_REVIEW = "aiReview";
    public static final String NODE_HUMAN_APPROVAL = "humanApproval";
    public static final String NODE_REFUND = "refund";
    public static final String NODE_REJECT = "reject";

    public static final String KEY_ORDER_ID = "orderId";
    public static final String KEY_AMOUNT_YUAN = "amountYuan";
    public static final String KEY_DAYS_SINCE_PAYMENT = "daysSincePayment";
    public static final String KEY_SHIPPED = "shipped";
    public static final String KEY_EVIDENCE_PROVIDED = "evidenceProvided";
    public static final String KEY_VALID = "valid";
    public static final String KEY_ROUTE = "route";
    public static final String KEY_REASON = "reason";
    public static final String KEY_DECISION = "decision";
    public static final String KEY_AI_SUMMARY = "aiSummary";
    public static final String KEY_APPROVED = "approved";
    public static final String KEY_APPROVAL_DECISION = "approvalDecision";

    public static final String ROUTE_AUTO_APPROVE = "AUTO_APPROVE";
    public static final String ROUTE_AI_REVIEW = "AI_REVIEW";
    public static final String ROUTE_REJECT = "REJECT";
    public static final String DECISION_APPROVED = "APPROVED";
    public static final String DECISION_REJECTED = "REJECTED";

    private RefundWorkflow() {
    }

    public static WorkflowGraph build(ChatModel model) {
        Objects.requireNonNull(model, "model");

        WorkflowNode validate = state -> {
            String orderId = state.getString(KEY_ORDER_ID);
            Integer amount = state.getInt(KEY_AMOUNT_YUAN);
            Integer days = state.getInt(KEY_DAYS_SINCE_PAYMENT);
            Boolean shipped = state.getBoolean(KEY_SHIPPED);
            Boolean evidence = state.getBoolean(KEY_EVIDENCE_PROVIDED);
            boolean valid = orderId != null && !orderId.isBlank()
                    && amount != null && amount > 0
                    && days != null && days >= 0
                    && shipped != null && evidence != null;
            state.put(KEY_VALID, valid);
            if (!valid) {
                state.put(KEY_REASON, "申请信息不完整或参数非法");
            }
            return NodeResult.continueNext();
        };

        WorkflowNode ruleEvaluate = state -> {
            int amount = state.getInt(KEY_AMOUNT_YUAN);
            int days = state.getInt(KEY_DAYS_SINCE_PAYMENT);
            boolean shipped = Boolean.TRUE.equals(state.getBoolean(KEY_SHIPPED));
            boolean evidence = Boolean.TRUE.equals(state.getBoolean(KEY_EVIDENCE_PROVIDED));
            if (days > 7 || (shipped && !evidence)) {
                state.put(KEY_ROUTE, ROUTE_REJECT);
                state.put(KEY_REASON, "超过 7 天，或已发货但未提供凭证，不满足退款条件");
            } else if (amount <= 200 && !shipped) {
                state.put(KEY_ROUTE, ROUTE_AUTO_APPROVE);
                state.put(KEY_REASON, "小额且未发货，规则自动通过");
            } else {
                state.put(KEY_ROUTE, ROUTE_AI_REVIEW);
                state.put(KEY_REASON, "需要 AI 摘要与人工审批");
            }
            return NodeResult.continueNext();
        };

        WorkflowNode autoApprove = state -> {
            state.put(KEY_DECISION, DECISION_APPROVED);
            return NodeResult.finish();
        };

        WorkflowNode aiReview = state -> {
            String input = "请为以下退款申请生成不超过 80 字的中文风险摘要，只依据给定信息，不做最终审批决定：\n"
                    + "订单：" + state.getString(KEY_ORDER_ID) + "\n"
                    + "金额：" + state.getInt(KEY_AMOUNT_YUAN) + " 元\n"
                    + "支付后：" + state.getInt(KEY_DAYS_SINCE_PAYMENT) + " 天\n"
                    + "是否已发货：" + state.getBoolean(KEY_SHIPPED) + "\n"
                    + "是否提供凭证：" + state.getBoolean(KEY_EVIDENCE_PROVIDED);
            ChatResponse response = model.chat(List.of(
                    Message.system("你是退款审核助手。只输出简短风险摘要，不做最终审批决定，不要编造政策。"),
                    Message.user(input)), List.of());
            String content = response.firstMessage().content();
            state.put(KEY_AI_SUMMARY, content == null ? "" : content.trim());
            return NodeResult.continueNext();
        };

        WorkflowNode humanApproval = new HumanApprovalNode(state ->
                "请审批订单 " + state.getString(KEY_ORDER_ID) + " 的退款 "
                        + state.getInt(KEY_AMOUNT_YUAN) + " 元。AI 摘要："
                        + state.getString(KEY_AI_SUMMARY));

        WorkflowNode refund = state -> {
            state.put(KEY_DECISION, DECISION_APPROVED);
            state.put(KEY_REASON, "人工审批通过，执行退款（示例为模拟动作，不实际打款）");
            return NodeResult.finish();
        };

        WorkflowNode reject = state -> {
            state.put(KEY_DECISION, DECISION_REJECTED);
            if (DECISION_REJECTED.equals(state.getString(KEY_APPROVAL_DECISION))) {
                state.put(KEY_REASON, "人工审批拒绝");
            } else if (state.getString(KEY_REASON) == null
                    || state.getString(KEY_REASON).isBlank()) {
                state.put(KEY_REASON, "不符合退款条件");
            }
            return NodeResult.finish();
        };

        return WorkflowGraph.builder()
                .start(NODE_VALIDATE)
                .node(NODE_VALIDATE, validate)
                .node(NODE_RULE_EVALUATE, ruleEvaluate)
                .node(NODE_AUTO_APPROVE, autoApprove)
                .node(NODE_AI_REVIEW, aiReview)
                .node(NODE_HUMAN_APPROVAL, humanApproval)
                .node(NODE_REFUND, refund)
                .node(NODE_REJECT, reject)
                .edge(NODE_VALIDATE, state -> Boolean.TRUE.equals(state.getBoolean(KEY_VALID))
                        ? NODE_RULE_EVALUATE : NODE_REJECT)
                .edge(NODE_RULE_EVALUATE, state -> switch (state.getString(KEY_ROUTE)) {
                    case ROUTE_AUTO_APPROVE -> NODE_AUTO_APPROVE;
                    case ROUTE_AI_REVIEW -> NODE_AI_REVIEW;
                    case ROUTE_REJECT -> NODE_REJECT;
                    default -> throw new IllegalStateException("未知路由: " + state.getString(KEY_ROUTE));
                })
                .edge(NODE_AI_REVIEW, NODE_HUMAN_APPROVAL)
                .edge(NODE_HUMAN_APPROVAL, state -> DECISION_APPROVED.equals(
                        state.getString(KEY_APPROVAL_DECISION)) ? NODE_REFUND : NODE_REJECT)
                .build();
    }
}
