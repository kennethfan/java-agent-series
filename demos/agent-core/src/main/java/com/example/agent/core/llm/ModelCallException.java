package com.example.agent.core.llm;

import java.util.Objects;

/**
 * 可分类的模型调用异常（继承 A1 的 LlmException，兼容已有捕获逻辑）。
 * kind 决定是否可重试、是否应触发熔断/降级；statusCode 为 HTTP 状态（0 表示无）。
 */
public class ModelCallException extends LlmException {

    public enum Kind {
        TIMEOUT,
        NETWORK,
        RATE_LIMITED,
        SERVER_ERROR,
        AUTH_ERROR,
        CLIENT_ERROR,
        INVALID_RESPONSE,
        CIRCUIT_OPEN
    }

    private static final int MAX_ERROR_BODY = 500;

    private final Kind kind;
    private final int statusCode;

    public ModelCallException(Kind kind, String message) {
        this(kind, message, 0, null);
    }

    public ModelCallException(Kind kind, String message, Throwable cause) {
        this(kind, message, 0, cause);
    }

    public ModelCallException(Kind kind, String message, int statusCode) {
        this(kind, message, statusCode, null);
    }

    private ModelCallException(Kind kind, String message, int statusCode, Throwable cause) {
        super(message, cause);
        this.kind = Objects.requireNonNull(kind, "kind");
        if (statusCode < 0) {
            throw new IllegalArgumentException("statusCode 不能为负");
        }
        this.statusCode = statusCode;
    }

    public Kind kind() {
        return kind;
    }

    public int statusCode() {
        return statusCode;
    }

    /** 仅瞬时故障可重试；AUTH/CLIENT/INVALID/CIRCUIT_OPEN 不重试。 */
    public boolean retryable() {
        return switch (kind) {
            case TIMEOUT, NETWORK, RATE_LIMITED, SERVER_ERROR -> true;
            default -> false;
        };
    }

    /** 把非 2xx HTTP 响应映射为分类异常，并保留原客户端的状态码与错误体摘要。 */
    public static ModelCallException fromStatus(int statusCode, String body) {
        Kind kind;
        if (statusCode == 429) {
            kind = Kind.RATE_LIMITED;
        } else if (statusCode >= 500) {
            kind = Kind.SERVER_ERROR;
        } else if (statusCode == 401 || statusCode == 403) {
            kind = Kind.AUTH_ERROR;
        } else {
            kind = Kind.CLIENT_ERROR;
        }
        String summary = "模型返回 HTTP " + statusCode
                + (body == null || body.isBlank() ? "" : ": " + abbreviate(body));
        return new ModelCallException(kind, summary, statusCode);
    }

    private static String abbreviate(String text) {
        return text.length() <= MAX_ERROR_BODY
                ? text : text.substring(0, MAX_ERROR_BODY) + "...";
    }
}
