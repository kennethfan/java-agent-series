package com.example.agent.a01;

import com.example.agent.core.agent.Agent;
import com.example.agent.core.agent.AgentResult;
import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class MinimalAgentTest {

    @Test
    void toolLoopComputesThroughAddTool() {
        Deque<ChatResponse> script = new ArrayDeque<>();
        script.add(toolCallResponse("call_1", "add", "{\"a\":2,\"b\":3}"));
        script.add(answerResponse("2 + 3 = 5"));
        ChatModel model = (messages, tools) -> script.removeFirst();

        ToolRegistry tools = new ToolRegistry(new ObjectMapper())
                .register(new AddTool())
                .register(new TimeTool());

        Agent agent = new Agent(model, tools, "你是一个简洁的助手。", 5);
        AgentResult result = agent.run("2 + 3 等于几？");

        assertFalse(result.stoppedByLimit());
        assertEquals("2 + 3 = 5", result.answer());
        assertEquals(2, result.steps());

        Message toolMessage = result.transcript().get(3);
        assertEquals("tool", toolMessage.role());
        assertEquals("call_1", toolMessage.toolCallId());
        assertEquals("5", toolMessage.content());
    }

    private static ChatResponse toolCallResponse(String id, String name, String arguments) {
        Message message = Message.assistant("", List.of(
                new ToolCall(id, "function", new ToolCall.Function(name, arguments))));
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, message, "tool_calls")), null);
    }

    private static ChatResponse answerResponse(String content) {
        Message message = Message.assistant(content, null);
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, message, "stop")), null);
    }
}
