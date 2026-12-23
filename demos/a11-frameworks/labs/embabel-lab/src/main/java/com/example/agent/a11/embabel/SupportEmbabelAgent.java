package com.example.agent.a11.embabel;

import com.embabel.agent.api.annotation.AchievesGoal;
import com.embabel.agent.api.annotation.Action;
import com.embabel.agent.api.annotation.Agent;

/**
 * Embabel 1.5.5 注解式 Agent 声明示例（需要 Java 21；本系列主线运行在 JDK 17）。
 * 这里只验证注解声明与 JDK 21 编译，不启动 Spring 上下文或真实规划/模型调用。
 */
@Agent(name = "support-agent", description = "Embabel 示例：注解声明目标与动作")
public class SupportEmbabelAgent {

    public record RefundRequest(String orderId, int amountYuan) {
    }

    public record RefundDraft(String orderId, int amountYuan, boolean needsApproval) {
    }

    @Action(description = "根据订单金额生成退款草案", readOnly = true)
    public RefundDraft draftRefund(RefundRequest request) {
        boolean needsApproval = request.amountYuan() > 200;
        return new RefundDraft(request.orderId(), request.amountYuan(), needsApproval);
    }

    @AchievesGoal(description = "生成需要人工审批的退款草案")
    @Action(description = "达到目标：输出退款草案")
    public RefundDraft finalizeDraft(RefundDraft draft) {
        return draft;
    }
}
