package com.example.agent.core.plan;

/**
 * 计划器：把自然语言目标拆成可执行的步骤。
 */
public interface Planner {

    Plan plan(String goal);
}
