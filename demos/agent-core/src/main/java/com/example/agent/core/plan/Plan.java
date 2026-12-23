package com.example.agent.core.plan;

import java.util.List;

/**
 * 任务计划：目标 + 有序步骤，步骤编号必须从 1 开始连续递增。
 */
public record Plan(String goal, List<PlanStep> steps) {

    public Plan {
        if (goal == null || goal.isBlank()) {
            throw new IllegalArgumentException("计划目标不能为空");
        }
        if (steps == null || steps.isEmpty()) {
            throw new IllegalArgumentException("计划至少需要 1 个步骤");
        }
        steps = List.copyOf(steps);
        for (int i = 0; i < steps.size(); i++) {
            if (steps.get(i).index() != i + 1) {
                throw new IllegalArgumentException("步骤编号必须从 1 开始连续递增");
            }
        }
    }
}
