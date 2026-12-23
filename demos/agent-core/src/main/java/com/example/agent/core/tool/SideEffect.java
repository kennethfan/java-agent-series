package com.example.agent.core.tool;

/**
 * 工具副作用分级：决定能不能并行执行、能不能自动重试。
 */
public enum SideEffect {

    /** 只读、无副作用：可以并行执行，也可以在幂等前提下重试。 */
    READ_ONLY,

    /** 写操作：会修改外部状态，默认不并行、不自动重试。 */
    WRITE,

    /** 高危操作（删除、支付、外发消息等）：必须人工审批。 */
    DESTRUCTIVE;

    public boolean isReadOnly() {
        return this == READ_ONLY;
    }
}
