package com.example.agent.core.memory;

import java.util.Locale;

/**
 * 离线演示用的词袋哈希向量：英文按单词、中文按单字与二元组，哈希到固定维度并做 L2 归一化。
 *
 * <p>它只表达词面相似度，不理解同义词，也可能发生哈希碰撞；生产环境应替换为
 * 真实 Embedding 模型 + 向量数据库（A4）。</p>
 */
public final class HashingEmbedder implements Embedder {

    private final int dimensions;

    public HashingEmbedder(int dimensions) {
        if (dimensions < 8) {
            throw new IllegalArgumentException("dimensions 必须 >= 8");
        }
        this.dimensions = dimensions;
    }

    @Override
    public float[] embed(String text) {
        float[] vector = new float[dimensions];
        if (text == null || text.isBlank()) {
            return vector;
        }
        String normalized = text.toLowerCase(Locale.ROOT);
        StringBuilder ascii = new StringBuilder();
        StringBuilder cjk = new StringBuilder();
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (c >= 0x4e00 && c <= 0x9fff) {
                flushAscii(ascii, vector);
                cjk.append(c);
            } else if (c < 128 && Character.isLetterOrDigit(c)) {
                flushCjk(cjk, vector);
                ascii.append(c);
            } else {
                flushAscii(ascii, vector);
                flushCjk(cjk, vector);
            }
        }
        flushAscii(ascii, vector);
        flushCjk(cjk, vector);
        normalize(vector);
        return vector;
    }

    private void flushAscii(StringBuilder token, float[] vector) {
        if (token.length() == 0) {
            return;
        }
        add(vector, token.toString());
        token.setLength(0);
    }

    private void flushCjk(StringBuilder run, float[] vector) {
        if (run.length() == 0) {
            return;
        }
        String s = run.toString();
        for (int i = 0; i < s.length(); i++) {
            add(vector, String.valueOf(s.charAt(i)));
            if (i + 1 < s.length()) {
                add(vector, s.substring(i, i + 2));
            }
        }
        run.setLength(0);
    }

    private void add(float[] vector, String token) {
        int bucket = Math.floorMod(token.hashCode(), dimensions);
        vector[bucket] += 1.0f;
    }

    private void normalize(float[] vector) {
        double sum = 0;
        for (float value : vector) {
            sum += value * value;
        }
        double norm = Math.sqrt(sum);
        if (norm == 0) {
            return;
        }
        for (int i = 0; i < vector.length; i++) {
            vector[i] = (float) (vector[i] / norm);
        }
    }
}
