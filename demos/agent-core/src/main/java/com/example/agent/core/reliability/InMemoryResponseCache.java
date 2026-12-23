package com.example.agent.core.reliability;

import com.example.agent.core.model.ChatResponse;

import java.time.Duration;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * 内存 LRU + TTL 响应缓存（线程安全，教学用）。
 * 生产多实例应使用外部缓存（Redis 等）并设计键命名空间、失效与容量策略。
 */
public final class InMemoryResponseCache implements CachingChatModel.ResponseCache {

    private final int maxEntries;
    private final Duration ttl;
    private final LongSupplier nanoTime;
    private final LinkedHashMap<String, Entry> entries =
            new LinkedHashMap<>(16, 0.75f, true);

    public InMemoryResponseCache(int maxEntries, Duration ttl) {
        this(maxEntries, ttl, System::nanoTime);
    }

    public InMemoryResponseCache(int maxEntries, Duration ttl, LongSupplier nanoTime) {
        if (maxEntries < 1) {
            throw new IllegalArgumentException("maxEntries 必须 >= 1");
        }
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("ttl 必须大于 0");
        }
        this.maxEntries = maxEntries;
        this.ttl = ttl;
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
    }

    @Override
    public synchronized ChatResponse get(String key) {
        Objects.requireNonNull(key, "key");
        Entry entry = entries.get(key);
        if (entry == null) {
            return null;
        }
        if (nanoTime.getAsLong() - entry.expiresAtNanos >= 0) {
            entries.remove(key);
            return null;
        }
        return entry.response;
    }

    @Override
    public synchronized void put(String key, ChatResponse response) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(response, "response");
        long expiresAt = nanoTime.getAsLong() + ttl.toNanos();
        entries.put(key, new Entry(response, expiresAt));
        while (entries.size() > maxEntries) {
            Iterator<Map.Entry<String, Entry>> iterator = entries.entrySet().iterator();
            iterator.next();
            iterator.remove();
        }
    }

    public synchronized int size() {
        return entries.size();
    }

    public synchronized void clear() {
        entries.clear();
    }

    public int maxEntries() {
        return maxEntries;
    }

    public Duration ttl() {
        return ttl;
    }

    private record Entry(ChatResponse response, long expiresAtNanos) {
    }
}
