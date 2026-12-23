package com.example.agent.core.rag;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 按长度切分文档：优先在句号 / 换行等边界回退，并让相邻块保留 overlap 个字符的重叠。
 *
 * <p>overlap 的代价是重复内容与更多 token，收益是关键句子不容易被切断；
 * 实际大小和重叠长度应通过召回评估调整。</p>
 */
public final class DocumentChunker {

    private final int maxChars;
    private final int overlapChars;

    public DocumentChunker(int maxChars, int overlapChars) {
        if (maxChars < 20) {
            throw new IllegalArgumentException("maxChars 必须 >= 20");
        }
        if (overlapChars < 0 || overlapChars >= maxChars) {
            throw new IllegalArgumentException("overlapChars 必须满足 0 <= overlap < maxChars");
        }
        this.maxChars = maxChars;
        this.overlapChars = overlapChars;
    }

    public List<Chunk> chunk(Document document) {
        Objects.requireNonNull(document, "document");
        String text = document.text()
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .trim();
        if (text.isEmpty()) {
            return List.of();
        }

        List<Chunk> chunks = new ArrayList<>();
        int length = text.length();
        int start = 0;
        int index = 0;
        while (start < length) {
            int maxEnd = Math.min(length, start + maxChars);
            int end = maxEnd;
            if (maxEnd < length) {
                int minEnd = start + Math.max(1, maxChars * 2 / 3);
                for (int i = maxEnd - 1; i >= minEnd; i--) {
                    if (isBoundary(text.charAt(i))) {
                        end = i + 1;
                        break;
                    }
                }
            }
            String chunkText = text.substring(start, end).trim();
            if (!chunkText.isEmpty()) {
                chunks.add(new Chunk(document.id() + "#" + index, document.id(),
                        document.title(), index, chunkText, start, end));
                index++;
            }
            if (end >= length) {
                break;
            }
            int nextStart = Math.max(start + 1, end - overlapChars);
            while (nextStart < end && Character.isWhitespace(text.charAt(nextStart))) {
                nextStart++;
            }
            start = Math.min(nextStart, end);
        }
        return List.copyOf(chunks);
    }

    private static boolean isBoundary(char c) {
        return c == '\n' || c == '。' || c == '！' || c == '？'
                || c == '.' || c == '!' || c == '?';
    }
}
