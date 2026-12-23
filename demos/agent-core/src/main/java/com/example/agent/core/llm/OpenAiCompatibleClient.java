package com.example.agent.core.llm;

import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolDefinition;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * OpenAI 兼容的 Chat Completions 客户端（JDK HttpClient + Jackson，零框架依赖）。
 *
 * <p>默认对接 DeepSeek：baseUrl=https://api.deepseek.com，model=deepseek-chat。</p>
 */
public class OpenAiCompatibleClient implements ChatModel {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(120);

    private final HttpClient http;
    private final ObjectMapper mapper;
    private final String endpoint;
    private final String apiKey;
    private final String model;

    public OpenAiCompatibleClient(String baseUrl, String apiKey, String model) {
        this(HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build(),
                new ObjectMapper(), baseUrl, apiKey, model);
    }

    /** 包级构造器，便于测试时注入 HttpClient / ObjectMapper。 */
    OpenAiCompatibleClient(HttpClient http, ObjectMapper mapper,
                           String baseUrl, String apiKey, String model) {
        this.http = Objects.requireNonNull(http, "http");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.endpoint = endpoint(Objects.requireNonNull(baseUrl, "baseUrl"));
        this.apiKey = Objects.requireNonNull(apiKey, "apiKey");
        this.model = Objects.requireNonNull(model, "model");
    }

    private static String endpoint(String baseUrl) {
        String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return base.endsWith("/chat/completions") ? base : base + "/chat/completions";
    }

    @Override
    public ChatResponse chat(List<Message> messages, List<ToolDefinition> tools) {
        String body = buildRequestBody(messages, tools);

        HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(REQUEST_TIMEOUT)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (HttpTimeoutException e) {
            throw new ModelCallException(ModelCallException.Kind.TIMEOUT,
                    "调用模型超时: " + e.getMessage(), e);
        } catch (IOException e) {
            throw new ModelCallException(ModelCallException.Kind.NETWORK,
                    "调用模型失败: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ModelCallException(ModelCallException.Kind.TIMEOUT,
                    "调用模型被中断", e);
        }

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw ModelCallException.fromStatus(response.statusCode(), response.body());
        }

        try {
            return mapper.readValue(response.body(), ChatResponse.class);
        } catch (JsonProcessingException e) {
            throw new ModelCallException(ModelCallException.Kind.INVALID_RESPONSE,
                    "解析模型响应失败: " + e.getOriginalMessage(), e);
        }
    }

    private String buildRequestBody(List<Message> messages, List<ToolDefinition> tools) {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", model);
        root.set("messages", mapper.valueToTree(messages));
        if (tools != null && !tools.isEmpty()) {
            root.set("tools", mapper.valueToTree(tools));
        }
        try {
            return mapper.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new LlmException("构造请求体失败", e);
        }
    }

}
