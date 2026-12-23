package com.example.agent.a04;

import com.example.agent.core.rag.Document;

import java.util.List;

/**
 * 演示语料：退款政策、发货配送、Java Agent 学习笔记。
 */
public final class SampleDocuments {

    private SampleDocuments() {
    }

    public static List<Document> load() {
        return List.of(
                new Document("refund-policy", "退款政策",
                        "订单支付后 7 天内且尚未发货，可以申请全额退款。"
                                + "已发货订单不能直接退款，需要在收货后按退货流程办理。"
                                + "退款审核通过后，款项会在 3 个工作日内原路退回。"),
                new Document("shipping-policy", "发货与配送",
                        "订单支付后通常会在 1 至 2 个工作日内发货。"
                                + "发货后物流信息会在订单详情页更新。"
                                + "如遇节假日，发货时间可能顺延。"),
                new Document("agent-notes", "Java Agent 开发实战笔记",
                        "A1 手写最小 Agent 循环，理解 messages 与 tool_calls。"
                                + "A2 用注解生成工具 Schema，并做参数校验、副作用分级与并行执行。"
                                + "A3 管理上下文与记忆，包括 token 预算、滚动摘要和长期记忆检索。")
        );
    }
}
