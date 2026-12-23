package com.example.agent.core.plan;

/**
 * 计划中的一个步骤，编号从 1 开始连续递增。
 */
public record PlanStep(int index, String objective) {

    public PlanStep {
        if (index < 1) {
            throw new IllegalArgumentException("步骤编号必须 >= 1");
        }
        if (objective == null || objective.isBlank()) {
            throw new IllegalArgumentException("步骤目标不能为空");
        }
    }
}
