package com.example.agent.core.rag;

/**
 * 一条召回结果：切片与得分。召回阶段是向量相似度，重排阶段是可解释的相关性分数。
 */
public record RagHit(Chunk chunk, double score) {
}
