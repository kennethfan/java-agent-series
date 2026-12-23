package com.example.agent.a11.adk;

import com.google.adk.agents.LlmAgent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdkAgentFactoryTest {

    @Test
    void buildsLlmAgentDeclarationOffline() {
        LlmAgent agent = AdkAgentFactory.buildSupportAgent();

        assertEquals("support_agent", agent.name());
        assertEquals("售后客服助手（ADK 示例）", agent.description());
        assertTrue(agent.model().isPresent());
    }
}
