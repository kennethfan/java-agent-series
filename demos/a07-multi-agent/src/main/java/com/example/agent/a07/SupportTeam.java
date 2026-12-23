package com.example.agent.a07;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.multi.AgentCard;
import com.example.agent.core.multi.LlmRoleWorker;
import com.example.agent.core.multi.WorkerAgent;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 售后退款客服团队：三个角色各司其职。
 * order 只核对事实；refund 做初审并按规则交接；refund_specialist 做最终复核。
 */
public final class SupportTeam {

    public static final String ORDER = "order";
    public static final String REFUND = "refund";
    public static final String REFUND_SPECIALIST = "refund_specialist";

    private SupportTeam() {
    }

    public static Map<String, WorkerAgent> build(ChatModel model) {
        Objects.requireNonNull(model, "model");
        Map<String, WorkerAgent> team = new LinkedHashMap<>();

        team.put(ORDER, new LlmRoleWorker(
                new AgentCard(ORDER, "订单核对员",
                        "核对订单号、金额、支付天数、是否发货、是否有凭证；只报告事实，不做退款决定，不编造缺失字段。",
                        List.of("订单核对", "事实提取")),
                Set.of(),
                "只依据消息中给出的事实复述订单关键信息；缺少关键字段时明确说明缺少哪些字段；不要给出退款结论。",
                model));

        team.put(REFUND, new LlmRoleWorker(
                new AgentCard(REFUND, "退款初审员",
                        "按退款政策初审：金额超过 200 元或已发货的申请必须转交退款复核专员；不符合条件的给出拒绝理由。",
                        List.of("退款政策初审")),
                Set.of(REFUND_SPECIALIST),
                "政策：支付后 7 天内且未发货、金额不超过 200 元 → 可直接完成并说明自动通过；"
                        + "超过 7 天，或已发货但未提供凭证 → 直接完成并说明拒绝理由；"
                        + "金额超过 200 元，或已发货且未超过 7 天并有凭证 → 必须转交 refund_specialist 复核，不要自行给出最终结论。",
                model));

        team.put(REFUND_SPECIALIST, new LlmRoleWorker(
                new AgentCard(REFUND_SPECIALIST, "退款复核专员",
                        "复核高金额或已发货的退款申请，依据事实给出明确结论与依据。",
                        List.of("退款复核", "例外处理")),
                Set.of(),
                "依据政策给出最终结论：超过 7 天或已发货无凭证 → 拒绝；已发货订单不能直接退款，需在收货后按退货流程办理；"
                        + "未发货且未超期 → 可以退款。说明依据，不能转交。",
                model));

        return Collections.unmodifiableMap(team);
    }
}
