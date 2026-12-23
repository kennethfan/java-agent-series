package com.example.agent.core.rag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 离线演示用重排器：按查询词与片段（标题 + 正文）的词面覆盖率重新打分。
 * 不理解语义和否定关系，生产应替换为 Cross-Encoder 或 LLM 重排。
 */
public final class KeywordReranker implements Reranker {

    private static final Pattern ASCII_WORD = Pattern.compile("[a-z0-9_]+");

    @Override
    public List<RagHit> rerank(String query, List<RagHit> candidates, int topN) {
        if (topN < 1 || candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        Set<String> queryTerms = terms(query == null ? "" : query);
        List<RagHit> rescored = new ArrayList<>(candidates.size());
        for (RagHit candidate : candidates) {
            Chunk chunk = candidate.chunk();
            Set<String> chunkTerms = terms(chunk.title() + "\n" + chunk.text());
            long matched = queryTerms.stream().filter(chunkTerms::contains).count();
            double score = queryTerms.isEmpty() ? 0 : matched / (double) queryTerms.size();
            rescored.add(new RagHit(chunk, score));
        }
        rescored.sort(Comparator.comparingDouble(RagHit::score).reversed());
        return List.copyOf(rescored.subList(0, Math.min(topN, rescored.size())));
    }

    private static Set<String> terms(String text) {
        Set<String> result = new HashSet<>();
        String normalized = text.toLowerCase(Locale.ROOT);
        Matcher matcher = ASCII_WORD.matcher(normalized);
        while (matcher.find()) {
            result.add(matcher.group());
        }
        StringBuilder cjk = new StringBuilder();
        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (c >= 0x4e00 && c <= 0x9fff) {
                cjk.append(c);
            } else {
                addCjk(cjk, result);
                cjk.setLength(0);
            }
        }
        addCjk(cjk, result);
        return result;
    }

    private static void addCjk(StringBuilder run, Set<String> out) {
        if (run.length() == 0) {
            return;
        }
        String s = run.toString();
        for (int i = 0; i < s.length(); i++) {
            out.add(String.valueOf(s.charAt(i)));
            if (i + 1 < s.length()) {
                out.add(s.substring(i, i + 2));
            }
        }
    }
}
