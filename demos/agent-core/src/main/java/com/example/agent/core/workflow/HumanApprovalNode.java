package com.example.agent.core.workflow;

import java.util.Objects;
import java.util.function.Function;

/**
 * 人工审批节点：state 中没有 decisionKey 时暂停并返回提示；
 * resume 注入 decisionKey 后重新执行本节点，把结果写入 resultKey 并继续。
 */
public final class HumanApprovalNode implements WorkflowNode {

    public static final String DEFAULT_DECISION_KEY = "approved";
    public static final String DEFAULT_RESULT_KEY = "approvalDecision";

    private final Function<WorkflowState, String> promptBuilder;
    private final String decisionKey;
    private final String resultKey;

    public HumanApprovalNode(String prompt) {
        this(state -> prompt);
    }

    public HumanApprovalNode(Function<WorkflowState, String> promptBuilder) {
        this(promptBuilder, DEFAULT_DECISION_KEY, DEFAULT_RESULT_KEY);
    }

    public HumanApprovalNode(Function<WorkflowState, String> promptBuilder,
                              String decisionKey, String resultKey) {
        if (decisionKey == null || decisionKey.isBlank()) {
            throw new IllegalArgumentException("decisionKey 不能为空");
        }
        if (resultKey == null || resultKey.isBlank()) {
            throw new IllegalArgumentException("resultKey 不能为空");
        }
        this.promptBuilder = Objects.requireNonNull(promptBuilder, "promptBuilder");
        this.decisionKey = decisionKey;
        this.resultKey = resultKey;
    }

    @Override
    public NodeResult execute(WorkflowState state) {
        if (!state.contains(decisionKey)) {
            String prompt = promptBuilder.apply(state);
            if (prompt == null || prompt.isBlank()) {
                throw new IllegalStateException("审批提示语不能为空");
            }
            return NodeResult.pause(prompt);
        }
        Boolean approved = state.getBoolean(decisionKey);
        if (approved == null) {
            throw new IllegalArgumentException("审批键 " + decisionKey + " 不能为空");
        }
        state.put(resultKey, approved ? "APPROVED" : "REJECTED");
        return NodeResult.continueNext();
    }
}
