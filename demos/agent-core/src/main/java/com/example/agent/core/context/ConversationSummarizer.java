package com.example.agent.core.context;

import com.example.agent.core.model.Message;

import java.util.List;

/**
 * 把较早的对话压缩成摘要。实现可以调用模型，也可以是测试替身。
 */
public interface ConversationSummarizer {

    String summarize(String previousSummary, List<Message> olderMessages);
}
