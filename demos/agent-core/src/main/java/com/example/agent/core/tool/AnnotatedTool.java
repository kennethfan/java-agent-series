package com.example.agent.core.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * 由 {@code @AgentTool} 方法生成的可调用工具。
 *
 * <p>职责：参数校验（必填 / 类型 / 未知字段 / 枚举取值）、类型转换、反射调用、结果序列化。</p>
 */
public final class AnnotatedTool implements Tool, ToolAttributes {

    private final String name;
    private final String description;
    private final JsonNode parameters;
    private final SideEffect sideEffect;
    private final boolean idempotent;
    private final Object target;
    private final Method method;
    private final List<ParamBinding> bindings;
    private final ObjectMapper mapper;

    /** 方法参数与注解描述之间的绑定关系。 */
    record ParamBinding(String name, String description, boolean required, Class<?> type) {
    }

    AnnotatedTool(String name, String description, JsonNode parameters,
                  SideEffect sideEffect, boolean idempotent,
                  Object target, Method method, List<ParamBinding> bindings,
                  ObjectMapper mapper) {
        this.name = Objects.requireNonNull(name, "name");
        this.description = description == null ? "" : description;
        this.parameters = Objects.requireNonNull(parameters, "parameters");
        this.sideEffect = Objects.requireNonNull(sideEffect, "sideEffect");
        this.idempotent = idempotent;
        this.target = Objects.requireNonNull(target, "target");
        this.method = Objects.requireNonNull(method, "method");
        this.bindings = List.copyOf(bindings);
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public String description() {
        return description;
    }

    @Override
    public JsonNode parameters() {
        return parameters;
    }

    @Override
    public SideEffect sideEffect() {
        return sideEffect;
    }

    @Override
    public boolean idempotent() {
        return idempotent;
    }

    @Override
    public String execute(JsonNode arguments) throws Exception {
        if (arguments == null || !arguments.isObject()) {
            throw new IllegalArgumentException("参数校验失败：arguments 必须是 JSON 对象");
        }

        Set<String> allowed = new HashSet<>();
        for (ParamBinding binding : bindings) {
            allowed.add(binding.name());
        }
        Iterator<String> fields = arguments.fieldNames();
        while (fields.hasNext()) {
            String field = fields.next();
            if (!allowed.contains(field)) {
                throw new IllegalArgumentException(
                        "参数校验失败：未知参数 " + field + "，可用参数 " + allowed);
            }
        }

        Object[] args = new Object[bindings.size()];
        for (int i = 0; i < bindings.size(); i++) {
            ParamBinding binding = bindings.get(i);
            JsonNode node = arguments.get(binding.name());
            if (node == null || node.isNull()) {
                if (binding.required()) {
                    throw new IllegalArgumentException("参数校验失败：缺少必填参数 " + binding.name());
                }
                args[i] = null;
                continue;
            }
            args[i] = convert(binding, node);
        }

        Object result;
        try {
            result = method.invoke(target, args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            if (cause instanceof Exception exception) {
                throw exception;
            }
            throw new RuntimeException(cause);
        }

        if (result == null) {
            return "";
        }
        if (result instanceof String text) {
            return text;
        }
        return mapper.writeValueAsString(result);
    }

    private Object convert(ParamBinding binding, JsonNode node) {
        Class<?> type = binding.type();
        if (type == String.class) {
            if (!node.isTextual()) {
                throw typeError(binding, "string", node);
            }
            return node.textValue();
        }
        if (type == int.class || type == Integer.class) {
            if (!node.isIntegralNumber() || !node.canConvertToInt()) {
                throw typeError(binding, "integer", node);
            }
            return node.intValue();
        }
        if (type == long.class || type == Long.class) {
            if (!node.isIntegralNumber() || !node.canConvertToLong()) {
                throw typeError(binding, "integer", node);
            }
            return node.longValue();
        }
        if (type == double.class || type == Double.class) {
            if (!node.isNumber()) {
                throw typeError(binding, "number", node);
            }
            return node.doubleValue();
        }
        if (type == float.class || type == Float.class) {
            if (!node.isNumber()) {
                throw typeError(binding, "number", node);
            }
            return (float) node.doubleValue();
        }
        if (type == BigDecimal.class) {
            if (!node.isNumber()) {
                throw typeError(binding, "number", node);
            }
            return node.decimalValue();
        }
        if (type == boolean.class || type == Boolean.class) {
            if (!node.isBoolean()) {
                throw typeError(binding, "boolean", node);
            }
            return node.booleanValue();
        }
        if (type.isEnum()) {
            if (!node.isTextual()) {
                throw typeError(binding, "string", node);
            }
            String text = node.textValue();
            for (Object constant : type.getEnumConstants()) {
                if (((Enum<?>) constant).name().equals(text)) {
                    return constant;
                }
            }
            throw new IllegalArgumentException("参数校验失败：参数 " + binding.name()
                    + " 取值非法，可选值 " + enumValues(type));
        }
        throw new IllegalArgumentException("参数校验失败：不支持参数 " + binding.name()
                + " 的类型 " + type.getSimpleName());
    }

    private static IllegalArgumentException typeError(ParamBinding binding, String expected, JsonNode actual) {
        return new IllegalArgumentException("参数校验失败：参数 " + binding.name()
                + " 期望类型 " + expected + "，实际为 "
                + actual.getNodeType().name().toLowerCase(Locale.ROOT));
    }

    private static String enumValues(Class<?> type) {
        StringBuilder sb = new StringBuilder("[");
        Object[] constants = type.getEnumConstants();
        for (int i = 0; i < constants.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(((Enum<?>) constants[i]).name());
        }
        return sb.append(']').toString();
    }
}
