package com.example.agent.core.workflow;

/**
 * 工作流节点。节点可以修改 state，并返回继续、暂停或完成。
 * 节点应尽量幂等；暂停节点在恢复时会被重新执行。
 */
@FunctionalInterface
public interface WorkflowNode {

    NodeResult execute(WorkflowState state);
}
