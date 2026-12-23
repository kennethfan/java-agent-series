package com.example.agent.core.rag;

import com.example.agent.core.memory.Embedder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 内存向量库：写入时对 chunk 文本做 Embedding，查询时用余弦相似度取 topK。
 * 生产环境替换为 pgvector / Qdrant 等向量数据库，并把 embedding 与存储解耦。
 */
public final class InMemoryVectorStore {

    private final Embedder embedder;
    private final List<IndexedChunk> items = new ArrayList<>();

    public InMemoryVectorStore(Embedder embedder) {
        this.embedder = Objects.requireNonNull(embedder, "embedder");
    }

    public void add(Chunk chunk) {
        Objects.requireNonNull(chunk, "chunk");
        items.add(new IndexedChunk(chunk, embedder.embed(chunk.text())));
    }

    public void addAll(List<Chunk> chunks) {
        if (chunks != null) {
            chunks.forEach(this::add);
        }
    }

    public int size() {
        return items.size();
    }

    public List<RagHit> search(String query, int topK) {
        if (topK < 1 || query == null || query.isBlank()) {
            return List.of();
        }
        float[] queryVector = embedder.embed(query);
        List<RagHit> hits = new ArrayList<>();
        for (IndexedChunk item : items) {
            double score = cosine(queryVector, item.vector());
            if (score > 0) {
                hits.add(new RagHit(item.chunk(), score));
            }
        }
        hits.sort(Comparator.comparingDouble(RagHit::score).reversed());
        return List.copyOf(hits.subList(0, Math.min(topK, hits.size())));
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

    private record IndexedChunk(Chunk chunk, float[] vector) {
    }
}
