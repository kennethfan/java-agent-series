package com.example.agent.core.rag;

import java.util.List;

/**
 * 重排器：在向量召回之后，用更精细的信号重新排序候选片段。
 * 生产可用 Cross-Encoder 或 LLM 重排；示例用关键词重叠模拟。
 */
public interface Reranker {

    List<RagHit> rerank(String query, List<RagHit> candidates, int topN);
}
