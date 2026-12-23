package com.example.agent.core.tool;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 模型可以调用的一个工具。
 */
public interface Tool {

    /** 工具名，需在注册表内唯一，模型据此选择工具。 */
    String name();

    /** 给模型看的用途说明，越清晰模型选得越准。 */
    String description();

    /** 参数的 JSON Schema（type=object 的对象）。 */
    JsonNode parameters();

    /**
     * 执行工具并返回文本结果。
     * 抛出的异常会被 {@link ToolRegistry} 捕获并转成模型可见的 ERROR 文本。
     */
    String execute(JsonNode arguments) throws Exception;
}
