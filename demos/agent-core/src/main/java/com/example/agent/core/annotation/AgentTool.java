package com.example.agent.core.annotation;

import com.example.agent.core.tool.SideEffect;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标注一个方法为 Agent 可调用的工具。
 *
 * <p>默认按最保守的 {@link SideEffect#WRITE}、非幂等处理：
 * 没有显式声明只读的工具不会被并行执行。</p>
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface AgentTool {

    /** 工具名，需在注册表内唯一，建议 snake_case。 */
    String name();

    /** 给模型看的用途说明：什么时候该用、什么时候不该用。 */
    String description();

    /** 副作用级别，默认保守按 WRITE 处理。 */
    SideEffect sideEffect() default SideEffect.WRITE;

    /** 同一参数重复调用是否安全；并发与自动重试都需要它为 true。 */
    boolean idempotent() default false;
}
