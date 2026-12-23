package com.example.agent.core.memory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 内存版长期记忆：Map 保存原文，另存向量；{@link #search} 用余弦相似度取 topK。
 *
 * <p>生产环境可替换为向量数据库（A4），并补充持久化、TTL、按用户隔离与删除策略。</p>
 */
public final class InMemoryLongTermStore {

    private final Embedder embedder;
    private final Map<String, MemoryRecord> records = new LinkedHashMap<>();
    private final Map<String, float[]> vectors = new LinkedHashMap<>();

    public InMemoryLongTermStore(Embedder embedder) {
        this.embedder = Objects.requireNonNull(embedder, "embedder");
    }

    public void remember(MemoryRecord record) {
        Objects.requireNonNull(record, "record");
        records.put(record.id(), record);
        vectors.put(record.id(), embedder.embed(record.text()));
    }

    public boolean forget(String id) {
        vectors.remove(id);
        return records.remove(id) != null;
    }

    public int size() {
        return records.size();
    }

    public List<ScoredMemory> search(String query, int topK) {
        if (topK < 1 || query == null || query.isBlank()) {
            return List.of();
        }
        float[] queryVector = embedder.embed(query);
        List<ScoredMemory> scored = new ArrayList<>();
        for (Map.Entry<String, MemoryRecord> entry : records.entrySet()) {
            double similarity = cosine(queryVector, vectors.get(entry.getKey()));
            if (similarity > 0) {
                scored.add(new ScoredMemory(entry.getValue(), similarity));
            }
        }
        scored.sort(Comparator.comparingDouble(ScoredMemory::score).reversed());
        return List.copyOf(scored.subList(0, Math.min(topK, scored.size())));
    }

    private static double cosine(float[] a, float[] b) {
        double dot = 0;
        double normA = 0;
        double normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        if (normA == 0 || normB == 0) {
            return 0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    public record ScoredMemory(MemoryRecord record, double score) {
    }
}
