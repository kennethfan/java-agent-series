package com.example.agent.core.tool;

/**
 * 工具的执行属性。手写的 {@link Tool} 也可以实现它来声明只读 / 幂等。
 */
public interface ToolAttributes {

    SideEffect sideEffect();

    boolean idempotent();
}
