package com.example.agent.core.tool;

import com.example.agent.core.annotation.AgentTool;
import com.example.agent.core.annotation.AgentToolParam;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 扫描对象上标注 {@code @AgentTool} 的方法，生成 {@link AnnotatedTool} 列表。
 *
 * <p>参数类型支持：String、int/Integer、long/Long、double/Double、float/Float、
 * BigDecimal、boolean/Boolean、枚举；其他复杂类型请手写 {@link Tool} 或扩展工厂。</p>
 */
public final class AnnotatedToolFactory {

    private AnnotatedToolFactory() {
    }

    public static List<AnnotatedTool> from(Object bean) {
        return from(bean, new ObjectMapper());
    }

    public static List<AnnotatedTool> from(Object bean, ObjectMapper mapper) {
        Objects.requireNonNull(bean, "bean");
        Objects.requireNonNull(mapper, "mapper");

        List<AnnotatedTool> result = new ArrayList<>();
        for (Method method : bean.getClass().getDeclaredMethods()) {
            AgentTool tool = method.getAnnotation(AgentTool.class);
            if (tool == null) {
                continue;
            }
            method.setAccessible(true);
            result.add(create(bean, method, tool, mapper));
        }
        result.sort(Comparator.comparing(AnnotatedTool::name));
        return List.copyOf(result);
    }

    private static AnnotatedTool create(Object bean, Method method, AgentTool tool, ObjectMapper mapper) {
        if (tool.name().isBlank()) {
            throw new IllegalArgumentException("工具 name 不能为空");
        }
        ObjectNode schema = mapper.createObjectNode();
        schema.put("type", "object");
        ObjectNode properties = schema.putObject("properties");
        ArrayNode required = schema.putArray("required");

        Parameter[] parameters = method.getParameters();
        List<AnnotatedTool.ParamBinding> bindings = new ArrayList<>(parameters.length);
        for (Parameter parameter : parameters) {
            AgentToolParam annotation = parameter.getAnnotation(AgentToolParam.class);
            if (annotation == null) {
                throw new IllegalArgumentException(
                        "工具 " + tool.name() + " 的参数必须标注 @AgentToolParam");
            }
            if (annotation.name().isBlank()) {
                throw new IllegalArgumentException(
                        "工具 " + tool.name() + " 的参数名不能为空");
            }
            if (properties.has(annotation.name())) {
                throw new IllegalArgumentException(
                        "工具 " + tool.name() + " 的参数名重复: " + annotation.name());
            }
            if (!annotation.required() && parameter.getType().isPrimitive()) {
                throw new IllegalArgumentException(
                        "工具 " + tool.name() + " 的可选参数 " + annotation.name()
                                + " 不能是基本类型");
            }

            ObjectNode property = properties.putObject(annotation.name());
            property.put("type", jsonType(tool.name(), annotation.name(), parameter.getType()));
            property.put("description", annotation.description());
            if (parameter.getType().isEnum()) {
                ArrayNode values = property.putArray("enum");
                for (Object constant : parameter.getType().getEnumConstants()) {
                    values.add(((Enum<?>) constant).name());
                }
            }
            if (annotation.required()) {
                required.add(annotation.name());
            }
            bindings.add(new AnnotatedTool.ParamBinding(
                    annotation.name(), annotation.description(),
                    annotation.required(), parameter.getType()));
        }

        return new AnnotatedTool(tool.name(), tool.description(), schema,
                tool.sideEffect(), tool.idempotent(), bean, method, bindings, mapper);
    }

    private static String jsonType(String toolName, String paramName, Class<?> type) {
        if (type == String.class) {
            return "string";
        }
        if (type == int.class || type == Integer.class
                || type == long.class || type == Long.class) {
            return "integer";
        }
        if (type == double.class || type == Double.class
                || type == float.class || type == Float.class
                || type == BigDecimal.class) {
            return "number";
        }
        if (type == boolean.class || type == Boolean.class) {
            return "boolean";
        }
        if (type.isEnum()) {
            return "string";
        }
        throw new IllegalArgumentException(
                "工具 " + toolName + " 的参数 " + paramName + " 类型不支持: " + type.getSimpleName());
    }
}
