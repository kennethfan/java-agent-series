package com.example.agent.core.workflow;

/**
 * 节点执行结果：继续沿出边路由、暂停等待人工输入，或直接完成。
 */
public record NodeResult(Type type, String prompt) {

    public enum Type {
        CONTINUE, PAUSE, FINISH
    }

    public NodeResult {
        if (type == null) {
            throw new IllegalArgumentException("type 不能为空");
        }
        if (type == Type.PAUSE) {
            if (prompt == null || prompt.isBlank()) {
                throw new IllegalArgumentException("PAUSE 必须提供非空提示语");
            }
        } else {
            prompt = null;
        }
    }

    public static NodeResult continueNext() {
        return new NodeResult(Type.CONTINUE, null);
    }

    public static NodeResult pause(String prompt) {
        return new NodeResult(Type.PAUSE, prompt);
    }

    public static NodeResult finish() {
        return new NodeResult(Type.FINISH, null);
    }
}
