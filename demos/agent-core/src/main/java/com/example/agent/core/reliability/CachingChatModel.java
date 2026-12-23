package com.example.agent.core.reliability;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolDefinition;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

/**
 * 响应缓存装饰器：按 messages + tools 的 SHA-256 键缓存 ChatResponse。
 * 注意：缓存实例必须按模型、提示词版本、用户/租户范围隔离；不要缓存有副作用/强时效的调用。
 */
public final class CachingChatModel implements ChatModel {

    public interface ResponseCache {
        ChatResponse get(String key);

        void put(String key, ChatResponse response);
    }

    private final ChatModel delegate;
    private final ResponseCache cache;
    private final ObjectMapper mapper;

    public CachingChatModel(ChatModel delegate, ResponseCache cache) {
        this(delegate, cache, new ObjectMapper());
    }

    public CachingChatModel(ChatModel delegate, ResponseCache cache, ObjectMapper mapper) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.cache = Objects.requireNonNull(cache, "cache");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    @Override
    public ChatResponse chat(List<Message> messages, List<ToolDefinition> tools) {
        String key = cacheKey(messages, tools);
        ChatResponse cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        ChatResponse response = delegate.chat(messages, tools);
        if (response != null) {
            cache.put(key, response);
        }
        return response;
    }

    private String cacheKey(List<Message> messages, List<ToolDefinition> tools) {
        try {
            String raw = mapper.writeValueAsString(messages == null ? List.of() : messages)
                    + "\n"
                    + mapper.writeValueAsString(tools == null ? List.of() : tools);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("构造缓存键失败", e);
        }
    }
}
