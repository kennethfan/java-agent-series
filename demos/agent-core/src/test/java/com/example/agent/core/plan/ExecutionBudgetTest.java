package com.example.agent.core.plan;

import com.example.agent.core.context.HeuristicTokenEstimator;
import com.example.agent.core.model.Message;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ExecutionBudgetTest {

    private final HeuristicTokenEstimator estimator = new HeuristicTokenEstimator();

    @Test
    void enforcesModelToolAndTokenLimits() {
        ExecutionBudget budget = new ExecutionBudget(1, 1, 1000, estimator);
        List<Message> messages = List.of(Message.user("你好"));
        budget.recordModelCall(messages);
        assertEquals(1, budget.modelCalls());

        ExecutionBudget.ExceededException modelEx = assertThrows(
                ExecutionBudget.ExceededException.class,
                () -> budget.recordModelCall(messages));
        assertEquals(ExecutionBudget.Limit.MODEL_CALLS, modelEx.limit());

        budget.recordToolCall();
        ExecutionBudget.ExceededException toolEx = assertThrows(
                ExecutionBudget.ExceededException.class,
                budget::recordToolCall);
        assertEquals(ExecutionBudget.Limit.TOOL_CALLS, toolEx.limit());

        ExecutionBudget tight = new ExecutionBudget(10, 10, 5, estimator);
        ExecutionBudget.ExceededException tokenEx = assertThrows(
                ExecutionBudget.ExceededException.class,
                () -> tight.recordModelCall(messages));
        assertEquals(ExecutionBudget.Limit.TOKENS, tokenEx.limit());
        assertEquals(0, tight.modelCalls());
    }
}
