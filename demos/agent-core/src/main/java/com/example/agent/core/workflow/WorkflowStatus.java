package com.example.agent.core.workflow;

/**
 * 工作流运行状态。RUNNING 表示可从中断点继续的进行中状态；WAITING_INPUT 表示等待人工输入。
 */
public enum WorkflowStatus {
    RUNNING,
    WAITING_INPUT,
    COMPLETED,
    FAILED
}
