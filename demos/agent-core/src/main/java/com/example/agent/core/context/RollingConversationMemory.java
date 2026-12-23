package com.example.agent.core.context;

import com.example.agent.core.model.Message;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 滚动对话记忆：保留最近若干完整轮次；超出 token 预算时，把最老的一轮交给
 * {@link ConversationSummarizer} 合并进摘要。
 *
 * <p>按「轮次」而不是单条消息裁剪，保证 assistant(tool_calls) 与对应的 tool 结果
 * 不会被拆散；最后一轮即使超出预算也保留，避免当前问题丢失。</p>
 */
public final class RollingConversationMemory {

    private final int maxRecentTokens;
    private final TokenEstimator estimator;
    private final ConversationSummarizer summarizer;
    private final List<List<Message>> turns = new ArrayList<>();
    private String summary = "";

    public RollingConversationMemory(int maxRecentTokens,
                                     TokenEstimator estimator,
                                     ConversationSummarizer summarizer) {
        if (maxRecentTokens < 1) {
            throw new IllegalArgumentException("maxRecentTokens 必须 >= 1");
        }
        this.maxRecentTokens = maxRecentTokens;
        this.estimator = Objects.requireNonNull(estimator, "estimator");
        this.summarizer = Objects.requireNonNull(summarizer, "summarizer");
    }

    /** 追加一个完整轮次（通常从 user 开始，到最后一个 assistant 结束）。 */
    public void addTurn(List<Message> turn) {
        if (turn == null || turn.isEmpty()) {
            return;
        }
        turns.add(List.copyOf(turn));
        compact();
    }

    public List<Message> recentMessages() {
        List<Message> all = new ArrayList<>();
        for (List<Message> turn : turns) {
            all.addAll(turn);
        }
        return List.copyOf(all);
    }

    public String summary() {
        return summary;
    }

    public int recentTokens() {
        return estimator.estimateAll(recentMessages());
    }

    public int turnCount() {
        return turns.size();
    }

    public int maxRecentTokens() {
        return maxRecentTokens;
    }

    private void compact() {
        while (turns.size() > 1 && recentTokens() > maxRecentTokens) {
            List<Message> oldest = turns.remove(0);
            String next = summarizer.summarize(summary, oldest);
            summary = next == null ? summary : next;
        }
    }
}
