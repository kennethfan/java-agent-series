package com.example.agent.core.multi;

/**
 * Worker 一次处理的明确结果：完成并给答案、请求交接给另一个 Agent，或失败。
 * 三种状态互斥，避免“既返回了答案又要求转交”这类模糊协议。
 */
public record WorkerResult(Status status, String answer,
                           String handoffTarget, String handoffInstruction, String error) {

    public enum Status {
        DONE, HANDOFF, FAILED
    }

    public WorkerResult {
        if (status == null) {
            throw new IllegalArgumentException("status 不能为空");
        }
        switch (status) {
            case DONE -> {
                requireText(answer, "DONE 的 answer");
                handoffTarget = null;
                handoffInstruction = null;
                error = null;
            }
            case HANDOFF -> {
                requireText(handoffTarget, "HANDOFF 的 handoffTarget");
                requireText(handoffInstruction, "HANDOFF 的 handoffInstruction");
                answer = null;
                error = null;
            }
            case FAILED -> {
                requireText(error, "FAILED 的 error");
                answer = null;
                handoffTarget = null;
                handoffInstruction = null;
            }
        }
    }

    public static WorkerResult done(String answer) {
        return new WorkerResult(Status.DONE, answer, null, null, null);
    }

    public static WorkerResult handoff(String target, String instruction) {
        return new WorkerResult(Status.HANDOFF, null, target, instruction, null);
    }

    public static WorkerResult failed(String error) {
        return new WorkerResult(Status.FAILED, null, null, null, error);
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
