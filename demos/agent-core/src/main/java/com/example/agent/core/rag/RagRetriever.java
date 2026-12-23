package com.example.agent.core.rag;

import java.util.List;
import java.util.Objects;

/**
 * 检索流水线：向量召回 candidateK 条 → 重排 → 取 topN 条送进上下文。
 */
public final class RagRetriever {

    private final InMemoryVectorStore store;
    private final Reranker reranker;

    public RagRetriever(InMemoryVectorStore store, Reranker reranker) {
        this.store = Objects.requireNonNull(store, "store");
        this.reranker = Objects.requireNonNull(reranker, "reranker");
    }

    public List<RagHit> retrieve(String query, int candidateK, int requestedTopN) {
        if (query == null || query.isBlank() || candidateK < 1 || requestedTopN < 1) {
            return List.of();
        }
        int topN = Math.min(requestedTopN, candidateK);
        List<RagHit> candidates = store.search(query, candidateK);
        return reranker.rerank(query, candidates, topN);
    }
}
