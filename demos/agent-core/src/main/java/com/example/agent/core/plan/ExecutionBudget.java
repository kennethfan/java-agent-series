package com.example.agent.core.plan;

import com.example.agent.core.context.TokenEstimator;
import com.example.agent.core.model.Message;

import java.util.List;
import java.util.Objects;

/**
 * 一次任务的执行预算：限制模型调用次数、工具调用次数和估算 token。
 * 每次模型调用按当前 messages 的估算 token 扣费（不含工具声明的开销，保守估计需额外预留）。
 */
public final class ExecutionBudget {

    public enum Limit {MODEL_CALLS, TOOL_CALLS, TOKENS}

    public static final class ExceededException extends RuntimeException {
        private final Limit limit;

        public ExceededException(Limit limit, String message) {
            super(message);
            this.limit = Objects.requireNonNull(limit, "limit");
        }

        public Limit limit() {
            return limit;
        }
    }

    private final int maxModelCalls;
    private final int maxToolCalls;
    private final int maxTokens;
    private final TokenEstimator estimator;
    private int modelCalls;
    private int toolCalls;
    private int tokensUsed;

    public ExecutionBudget(int maxModelCalls, int maxToolCalls, int maxTokens,
                           TokenEstimator estimator) {
        if (maxModelCalls < 1) {
            throw new IllegalArgumentException("maxModelCalls 必须 >= 1");
        }
        if (maxToolCalls < 0) {
            throw new IllegalArgumentException("maxToolCalls 必须 >= 0");
        }
        if (maxTokens < 1) {
            throw new IllegalArgumentException("maxTokens 必须 >= 1");
        }
        this.maxModelCalls = maxModelCalls;
        this.maxToolCalls = maxToolCalls;
        this.maxTokens = maxTokens;
        this.estimator = Objects.requireNonNull(estimator, "estimator");
    }

    public void recordModelCall(List<Message> messages) {
        if (modelCalls + 1 > maxModelCalls) {
            throw new ExceededException(Limit.MODEL_CALLS,
                    "模型调用次数超限: " + maxModelCalls);
        }
        int cost = estimator.estimateAll(messages);
        if (tokensUsed + cost > maxTokens) {
            throw new ExceededException(Limit.TOKENS,
                    "token 预算超限: " + maxTokens + "（已用 " + tokensUsed + "，本次约 " + cost + "）");
        }
        modelCalls++;
        tokensUsed += cost;
    }

    public void recordToolCall() {
        if (toolCalls + 1 > maxToolCalls) {
            throw new ExceededException(Limit.TOOL_CALLS,
                    "工具调用次数超限: " + maxToolCalls);
        }
        toolCalls++;
    }

    public int modelCalls() {
        return modelCalls;
    }

    public int toolCalls() {
        return toolCalls;
    }

    public int tokensUsed() {
        return tokensUsed;
    }

    public int maxModelCalls() {
        return maxModelCalls;
    }

    public int maxToolCalls() {
        return maxToolCalls;
    }

    public int maxTokens() {
        return maxTokens;
    }
}
