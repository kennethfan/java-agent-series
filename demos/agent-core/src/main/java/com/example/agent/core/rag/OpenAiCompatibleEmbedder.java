package com.example.agent.core.rag;

import com.example.agent.core.llm.LlmException;
import com.example.agent.core.memory.Embedder;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;

/**
 * OpenAI 兼容的 /embeddings 客户端（JDK HttpClient + Jackson）。
 * 不同厂商的 baseUrl、model 与维度不同，按服务商文档配置。
 */
public final class OpenAiCompatibleEmbedder implements Embedder {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(60);
    private static final int MAX_ERROR_BODY = 300;

    private final HttpClient http;
    private final ObjectMapper mapper;
    private final String endpoint;
    private final String apiKey;
    private final String model;

    public OpenAiCompatibleEmbedder(String baseUrl, String apiKey, String model) {
        this(HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build(),
                new ObjectMapper(), baseUrl, apiKey, model);
    }

    /** 包级构造器，便于测试注入 HttpClient / ObjectMapper。 */
    OpenAiCompatibleEmbedder(HttpClient http, ObjectMapper mapper,
                             String baseUrl, String apiKey, String model) {
        this.http = Objects.requireNonNull(http, "http");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.endpoint = endpoint(Objects.requireNonNull(baseUrl, "baseUrl"));
        this.apiKey = Objects.requireNonNull(apiKey, "apiKey");
        this.model = Objects.requireNonNull(model, "model");
    }

    private static String endpoint(String baseUrl) {
        String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return base.endsWith("/embeddings") ? base : base + "/embeddings";
    }

    @Override
    public float[] embed(String text) {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", model);
        root.put("input", text == null ? "" : text);
        String body;
        try {
            body = mapper.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new LlmException("构造 embedding 请求失败", e);
        }

        HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(REQUEST_TIMEOUT)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new LlmException("调用 embedding 失败: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("调用 embedding 被中断", e);
        }

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new LlmException("Embedding 返回 HTTP " + response.statusCode() + ": "
                    + abbreviate(response.body(), MAX_ERROR_BODY));
        }

        try {
            JsonNode rootNode = mapper.readTree(response.body());
            JsonNode data = rootNode.path("data");
            if (!data.isArray() || data.isEmpty()) {
                throw new LlmException("Embedding 响应缺少 data");
            }
            JsonNode embedding = data.get(0).path("embedding");
            if (!embedding.isArray() || embedding.isEmpty()) {
                throw new LlmException("Embedding 响应缺少 embedding 向量");
            }
            float[] vector = new float[embedding.size()];
            for (int i = 0; i < vector.length; i++) {
                if (!embedding.get(i).isNumber()) {
                    throw new LlmException("Embedding 向量含非数字元素");
                }
                vector[i] = (float) embedding.get(i).asDouble();
            }
            return vector;
        } catch (JsonProcessingException e) {
            throw new LlmException("解析 embedding 响应失败", e);
        }
    }

    private static String abbreviate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max) + "...";
    }
}
