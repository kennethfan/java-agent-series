package com.example.agent.a13;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Objects;

/**
 * JSON-RPC 2.0 的最小信封工具：MCP 与 A2A 的 JSON-RPC 绑定都建立在这层之上。
 * 只覆盖本篇离线演示需要的 request / notification / result / error 形状。
 */
public final class JsonRpc2 {

    public static final String VERSION = "2.0";
    public static final int PARSE_ERROR = -32700;
    public static final int INVALID_REQUEST = -32600;
    public static final int METHOD_NOT_FOUND = -32601;
    public static final int INVALID_PARAMS = -32602;
    public static final int INTERNAL_ERROR = -32603;

    private JsonRpc2() {
    }

    /** id 为 null 表示 notification（没有 id 字段，对端不应返回响应）。 */
    public record Request(JsonNode id, String method, JsonNode params) {

        public Request {
            if (method == null || method.isBlank()) {
                throw new IllegalArgumentException("method 不能为空");
            }
            if (id != null && !id.isNull() && !id.isTextual() && !id.isNumber()) {
                throw new IllegalArgumentException("id 必须是字符串、数字或 null");
            }
        }

        public boolean isNotification() {
            return id == null || id.isNull();
        }
    }

    public static final class RpcException extends RuntimeException {

        private final int code;
        private final JsonNode data;

        public RpcException(int code, String message) {
            this(code, message, null);
        }

        public RpcException(int code, String message, JsonNode data) {
            super(Objects.requireNonNull(message, "message"));
            if (code == 0) {
                throw new IllegalArgumentException("JSON-RPC 错误码不能为 0");
            }
            this.code = code;
            this.data = data;
        }

        public int code() {
            return code;
        }

        public JsonNode data() {
            return data;
        }
    }

    public static ObjectNode buildRequest(ObjectMapper mapper, JsonNode id, String method, JsonNode params) {
        Objects.requireNonNull(mapper, "mapper");
        if (method == null || method.isBlank()) {
            throw new IllegalArgumentException("method 不能为空");
        }
        ObjectNode root = mapper.createObjectNode();
        root.put("jsonrpc", VERSION);
        if (id != null && !id.isNull()) {
            root.set("id", id.deepCopy());
        }
        root.put("method", method);
        if (params != null && !params.isNull()) {
            root.set("params", params.deepCopy());
        }
        return root;
    }

    public static ObjectNode buildNotification(ObjectMapper mapper, String method, JsonNode params) {
        return buildRequest(mapper, null, method, params);
    }

    public static ObjectNode buildResult(ObjectMapper mapper, JsonNode id, JsonNode result) {
        Objects.requireNonNull(mapper, "mapper");
        ObjectNode root = mapper.createObjectNode();
        root.put("jsonrpc", VERSION);
        root.set("id", id == null || id.isNull() ? mapper.nullNode() : id.deepCopy());
        root.set("result", result == null || result.isNull() ? mapper.nullNode() : result.deepCopy());
        return root;
    }

    public static ObjectNode buildError(ObjectMapper mapper, JsonNode id, int code, String message,
                                        JsonNode data) {
        Objects.requireNonNull(mapper, "mapper");
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("error message 不能为空");
        }
        ObjectNode root = mapper.createObjectNode();
        root.put("jsonrpc", VERSION);
        root.set("id", id == null || id.isNull() ? mapper.nullNode() : id.deepCopy());
        ObjectNode error = root.putObject("error");
        error.put("code", code);
        error.put("message", message);
        if (data != null && !data.isNull()) {
            error.set("data", data.deepCopy());
        }
        return root;
    }

    /** 解析并校验一条客户端请求；不合法时抛 RpcException（带 JSON-RPC 错误码）。 */
    public static Request parseRequest(JsonNode message) {
        if (message == null || !message.isObject()) {
            throw new RpcException(INVALID_REQUEST, "JSON-RPC 请求必须是 JSON 对象");
        }
        JsonNode version = message.get("jsonrpc");
        if (version == null || !version.isTextual() || !VERSION.equals(version.asText())) {
            throw new RpcException(INVALID_REQUEST, "jsonrpc 必须为 \"2.0\"");
        }
        JsonNode method = message.get("method");
        if (method == null || !method.isTextual() || method.asText().isBlank()) {
            throw new RpcException(INVALID_REQUEST, "method 必须是非空字符串");
        }
        JsonNode id = message.get("id");
        if (id != null && !id.isNull() && !id.isTextual() && !id.isNumber()) {
            throw new RpcException(INVALID_REQUEST, "id 必须是字符串、数字或 null");
        }
        JsonNode params = message.get("params");
        if (params != null && !params.isNull() && !params.isObject() && !params.isArray()) {
            throw new RpcException(INVALID_REQUEST, "params 必须是对象、数组或省略");
        }
        return new Request(id, method.asText(), params);
    }
}
