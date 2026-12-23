package com.example.agent.core.context;

import com.example.agent.core.model.Message;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeuristicTokenEstimatorTest {

    private final TokenEstimator estimator = new HeuristicTokenEstimator();

    @Test
    void estimatesChineseHigherThanSameLengthAscii() {
        assertTrue(estimator.estimate("你好世界") > estimator.estimate("abcd"));
        assertEquals(0, estimator.estimate(""));
        assertTrue(estimator.estimate(Message.system("hi")) >= 5);
        assertTrue(estimator.estimateAll(List.of(Message.user("你好"))) > 0);
    }

    @Test
    void includesToolCallOverhead() {
        Message plain = Message.assistant("ok", null);
        Message withTool = Message.assistant("ok", List.of(
                new com.example.agent.core.model.ToolCall("c1", "function",
                        new com.example.agent.core.model.ToolCall.Function("get_order", "{}"))));
        assertTrue(estimator.estimate(withTool) > estimator.estimate(plain));
    }
}
