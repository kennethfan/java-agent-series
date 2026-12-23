package com.example.agent.core.context;

import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;

import java.util.List;

/**
 * 粗略的 token 估算器，用于演示上下文预算控制。
 * 不同模型的 tokenizer 不同，生产环境应替换为真实 tokenizer。
 */
public interface TokenEstimator {

    int estimate(String text);

    /** 每条消息额外计入少量 role / JSON 结构开销。 */
    default int estimate(Message message) {
        if (message == null) {
            return 0;
        }
        int tokens = 4 + estimate(message.content() == null ? "" : message.content());
        if (message.toolCalls() != null) {
            for (ToolCall call : message.toolCalls()) {
                if (call.function() != null) {
                    tokens += 8 + estimate(call.function().name() + call.function().arguments());
                }
            }
        }
        return tokens;
    }

    default int estimateAll(List<Message> messages) {
        if (messages == null) {
            return 0;
        }
        int total = 0;
        for (Message message : messages) {
            total += estimate(message);
        }
        return total;
    }
}
