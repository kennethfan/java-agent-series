package com.example.agent.core.llm;

import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolDefinition;

import java.util.List;

/**
 * 一次对话补全。实现可以是真实 HTTP 客户端，也可以是测试里的脚本化替身。
 */
public interface ChatModel {

    ChatResponse chat(List<Message> messages, List<ToolDefinition> tools);
}
