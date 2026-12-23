package com.example.agent.core.llm;

import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import com.example.agent.core.model.ToolDefinition;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * OpenAI 兼容的流式 Chat Completions 客户端（SSE）：增量回调文本，聚合 tool_calls 分片。
 * 超时/网络/状态码/解析错误统一映射为 ModelCallException，便于上层重试与熔断。
 */
public final class OpenAiCompatibleStreamingClient implements StreamingChatModel {

    private static final int MAX_ERROR_BODY = 500;

    private final HttpClient http;
    private final ObjectMapper mapper;
    private final String endpoint;
    private final String apiKey;
    private final String model;
    private final Duration requestTimeout;

    public OpenAiCompatibleStreamingClient(String baseUrl, String apiKey, String model) {
        this(baseUrl, apiKey, model, Duration.ofSeconds(10), Duration.ofSeconds(120));
    }

    public OpenAiCompatibleStreamingClient(String baseUrl, String apiKey, String model,
                                           Duration connectTimeout, Duration requestTimeout) {
        Objects.requireNonNull(baseUrl, "baseUrl");
        Objects.requireNonNull(apiKey, "apiKey");
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(connectTimeout, "connectTimeout");
        Objects.requireNonNull(requestTimeout, "requestTimeout");
        this.http = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
        this.mapper = new ObjectMapper();
        this.endpoint = endpoint(baseUrl);
        this.apiKey = apiKey;
        this.model = model;
        this.requestTimeout = requestTimeout;
    }

    private static String endpoint(String baseUrl) {
        String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return base.endsWith("/chat/completions") ? base : base + "/chat/completions";
    }

    @Override
    public StreamResult stream(List<Message> messages, List<ToolDefinition> tools,
                               Consumer<String> onDelta) {
        Objects.requireNonNull(onDelta, "onDelta");
        String body = buildRequestBody(messages, tools);
        HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(requestTimeout)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        HttpResponse<InputStream> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (HttpTimeoutException e) {
            throw new ModelCallException(ModelCallException.Kind.TIMEOUT,
                    "流式调用超时: " + e.getMessage(), e);
        } catch (IOException e) {
            throw new ModelCallException(ModelCallException.Kind.NETWORK,
                    "流式调用失败: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ModelCallException(ModelCallException.Kind.TIMEOUT,
                    "流式调用被中断", e);
        }

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            String errorBody;
            try (InputStream in = response.body()) {
                errorBody = new String(in.readNBytes(MAX_ERROR_BODY), StandardCharsets.UTF_8);
            } catch (IOException e) {
                errorBody = "";
            }
            throw ModelCallException.fromStatus(response.statusCode(), errorBody);
        }

        Accumulator accumulator = new Accumulator(onDelta);
        try (InputStream in = response.body();
             Reader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            SseParser.parse(reader, event -> {
                if ("[DONE]".equals(event.data().trim())) {
                    return;
                }
                JsonNode root;
                try {
                    root = mapper.readTree(event.data());
                } catch (JsonProcessingException e) {
                    throw new ModelCallException(ModelCallException.Kind.INVALID_RESPONSE,
                            "解析流式响应失败: " + e.getOriginalMessage(), e);
                }
                accumulator.accept(root);
            });
        } catch (IOException e) {
            throw new ModelCallException(ModelCallException.Kind.NETWORK,
                    "读取流式响应失败: " + e.getMessage(), e);
        }
        return accumulator.result();
    }

    private String buildRequestBody(List<Message> messages, List<ToolDefinition> tools) {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", model);
        root.put("stream", true);
        root.set("messages", mapper.valueToTree(messages));
        if (tools != null && !tools.isEmpty()) {
            root.set("tools", mapper.valueToTree(tools));
        }
        try {
            return mapper.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new ModelCallException(ModelCallException.Kind.CLIENT_ERROR,
                    "构造流式请求体失败", e);
        }
    }

    private final class Accumulator {

        private final Consumer<String> onDelta;
        private final StringBuilder content = new StringBuilder();
        private final Map<Integer, ToolCallBuilder> toolCalls = new TreeMap<>();
        private String finishReason = "";

        private Accumulator(Consumer<String> onDelta) {
            this.onDelta = onDelta;
        }

        private void accept(JsonNode root) {
            JsonNode error = root.get("error");
            if (error != null && !error.isNull()) {
                throw new ModelCallException(ModelCallException.Kind.INVALID_RESPONSE,
                        "流式响应返回错误: " + error);
            }
            JsonNode choices = root.path("choices");
            if (!choices.isArray() || choices.isEmpty()) {
                return;
            }
            JsonNode choice = choices.get(0);
            JsonNode finish = choice.get("finish_reason");
            if (finish != null && !finish.isNull() && !finish.asText().isBlank()) {
                finishReason = finish.asText();
            }
            JsonNode delta = choice.path("delta");
            JsonNode text = delta.get("content");
            if (text != null && text.isTextual() && !text.asText().isEmpty()) {
                String piece = text.asText();
                content.append(piece);
                onDelta.accept(piece);
            }
            JsonNode toolCallDeltas = delta.get("tool_calls");
            if (toolCallDeltas != null && toolCallDeltas.isArray()) {
                for (JsonNode part : toolCallDeltas) {
                    int index = part.has("index") ? part.get("index").asInt(0) : 0;
                    ToolCallBuilder builder = toolCalls.computeIfAbsent(
                            index, key -> new ToolCallBuilder());
                    if (part.hasNonNull("id")) {
                        builder.id = part.get("id").asText();
                    }
                    if (part.hasNonNull("type")) {
                        builder.type = part.get("type").asText();
                    }
                    JsonNode function = part.get("function");
                    if (function == null || function.isNull()) {
                        continue;
                    }
                    if (function.hasNonNull("name")) {
                        builder.name.append(function.get("name").asText());
                    }
                    if (function.hasNonNull("arguments")) {
                        builder.arguments.append(function.get("arguments").asText());
                    }
                }
            }
        }

        private StreamResult result() {
            List<ToolCall> calls = new ArrayList<>();
            for (Map.Entry<Integer, ToolCallBuilder> entry : toolCalls.entrySet()) {
                calls.add(entry.getValue().build(entry.getKey()));
            }
            return new StreamResult(content.toString(), calls, finishReason);
        }
    }

    private static final class ToolCallBuilder {

        private String id;
        private String type = "function";
        private final StringBuilder name = new StringBuilder();
        private final StringBuilder arguments = new StringBuilder();

        private ToolCall build(int index) {
            String finalId = (id == null || id.isBlank()) ? "call-" + index : id;
            String finalType = (type == null || type.isBlank()) ? "function" : type;
            return new ToolCall(finalId, finalType,
                    new ToolCall.Function(name.toString(), arguments.toString()));
        }
    }
}
