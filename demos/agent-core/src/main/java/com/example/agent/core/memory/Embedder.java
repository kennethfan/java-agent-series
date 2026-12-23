package com.example.agent.core.memory;

/**
 * 文本向量化。演示用 {@link HashingEmbedder}；生产环境可换成真实 Embedding 模型（A4）。
 */
public interface Embedder {

    float[] embed(String text);
}
