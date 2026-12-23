package com.example.agent.core.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 描述工具方法的一个参数：用于生成 JSON Schema，并在调用前做校验与类型转换。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
public @interface AgentToolParam {

    /** 暴露给模型的参数名，建议 snake_case。 */
    String name();

    /** 参数说明，最好带示例值。 */
    String description();

    /** 是否必填，默认必填。 */
    boolean required() default true;
}
