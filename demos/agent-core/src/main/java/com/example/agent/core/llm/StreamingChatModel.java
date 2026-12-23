package com.example.agent.core.llm;

import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolDefinition;

import java.util.List;
import java.util.function.Consumer;

/**
 * 流式对话补全：文本增量通过 onDelta 回调，最后返回累计结果（含工具调用分片聚合）。
 */
public interface StreamingChatModel {

    StreamResult stream(List<Message> messages, List<ToolDefinition> tools,
                        Consumer<String> onDelta);
}
