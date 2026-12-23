package com.example.agent.core.context;

import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RollingConversationMemoryTest {

    @Test
    void compactsOldestTurnsUntilWithinBudget() {
        List<List<Message>> summarized = new ArrayList<>();
        RollingConversationMemory memory = new RollingConversationMemory(
                60, new HeuristicTokenEstimator(), (previous, older) -> {
                    summarized.add(older);
                    return "summary-" + summarized.size();
                });

        List<Message> turn1 = turn("第一轮问题：把这段话记住。", "第一轮回答：好的，我记住了。");
        List<Message> turn2 = turn("第二轮问题：再帮我看看。", "第二轮回答：没问题。");
        List<Message> turn3 = turn("第三轮问题：继续。", "第三轮回答：收到。");

        memory.addTurn(turn1);
        memory.addTurn(turn2);
        memory.addTurn(turn3);

        assertTrue(summarized.size() >= 1, "超出预算后应触发摘要");
        assertEquals(turn1, summarized.get(0));
        assertFalse(memory.recentMessages().contains(turn1.get(0)));
        assertTrue(memory.recentMessages().contains(turn3.get(0)));
        assertEquals("summary-" + summarized.size(), memory.summary());
        assertTrue(memory.turnCount() >= 1);
    }

    @Test
    void keepsLastTurnEvenWhenItExceedsBudget() {
        RollingConversationMemory memory = new RollingConversationMemory(
                1, new HeuristicTokenEstimator(), (previous, older) -> "unused");
        List<Message> turn = turn("一个很长的问题", "一个很长的回答");
        memory.addTurn(turn);

        assertEquals(1, memory.turnCount());
        assertEquals(turn, memory.recentMessages());
        assertEquals("", memory.summary());
    }

    @Test
    void toolMessagesInCurrentTurnStayTogether() {
        List<Message> toolTurn = List.of(
                Message.user("查订单"),
                Message.assistant("", List.of(new ToolCall("call_1", "function",
                        new ToolCall.Function("get_order_status", "{}")))),
                Message.tool("call_1", "{\"status\":\"PAID\"}"),
                Message.assistant("订单已支付。", null));

        RollingConversationMemory memory = new RollingConversationMemory(
                500, new HeuristicTokenEstimator(), (previous, older) -> "unused");
        memory.addTurn(toolTurn);

        assertEquals(toolTurn, memory.recentMessages());
        assertTrue(memory.recentMessages().stream().anyMatch(m -> "tool".equals(m.role())));
    }

    private static List<Message> turn(String user, String assistant) {
        return List.of(Message.user(user), Message.assistant(assistant, null));
    }
}
