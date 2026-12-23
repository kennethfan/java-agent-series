package com.example.agent.a11.adk;

import com.google.adk.agents.LlmAgent;

/**
 * Google ADK for Java 2.0.1 最小声明：ADK 自带 Agent 运行时/多 Agent/工具/评测。
 * 这里仅验证离线构建 LlmAgent 声明；真正运行需要配置模型凭据与 Runner。
 */
public final class AdkAgentFactory {

    private AdkAgentFactory() {
    }

    public static LlmAgent buildSupportAgent() {
        return LlmAgent.builder()
                .name("support_agent")
                .description("售后客服助手（ADK 示例）")
                .model("gemini-2.0-flash")
                .instruction("先查询退款政策，再给出简洁回答；不要编造政策。")
                .build();
    }
}
