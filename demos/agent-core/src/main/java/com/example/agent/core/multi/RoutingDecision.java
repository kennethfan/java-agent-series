package com.example.agent.core.multi;

/**
 * Supervisor 的决策：委派给一个 Worker 并给出指令，或完成并给出最终回答。
 */
public record RoutingDecision(Action action, String workerId, String instruction,
                              String finalAnswer) {

    public enum Action {
        DELEGATE, FINAL
    }

    public RoutingDecision {
        if (action == null) {
            throw new IllegalArgumentException("action 不能为空");
        }
        switch (action) {
            case DELEGATE -> {
                requireText(workerId, "DELEGATE 的 workerId");
                requireText(instruction, "DELEGATE 的 instruction");
                finalAnswer = null;
            }
            case FINAL -> {
                requireText(finalAnswer, "FINAL 的 finalAnswer");
                workerId = null;
                instruction = null;
            }
        }
    }

    public static RoutingDecision delegate(String workerId, String instruction) {
        return new RoutingDecision(Action.DELEGATE, workerId, instruction, null);
    }

    public static RoutingDecision done(String finalAnswer) {
        return new RoutingDecision(Action.FINAL, null, null, finalAnswer);
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
