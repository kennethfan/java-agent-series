package com.example.agent.core.agent;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import com.example.agent.core.model.ToolDefinition;
import com.example.agent.core.tool.Tool;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentLoopTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void executesToolAndReturnsFinalAnswer() {
        ScriptedChatModel model = new ScriptedChatModel();
        model.enqueue(toolCallResponse("call_1", "add", "{\"a\":2,\"b\":3}"));
        model.enqueue(answerResponse("2 + 3 = 5"));

        Agent agent = new Agent(model, newRegistry(), "你是助手", 5);
        AgentResult result = agent.run("2 + 3 等于几？");

        assertFalse(result.stoppedByLimit());
        assertEquals("2 + 3 = 5", result.answer());
        assertEquals(2, result.steps());

        List<Message> transcript = result.transcript();
        assertEquals(List.of("system", "user", "assistant", "tool", "assistant"),
                transcript.stream().map(Message::role).toList());
        Message toolMessage = transcript.get(3);
        assertEquals("call_1", toolMessage.toolCallId());
        assertEquals("5", toolMessage.content());

        // 第二次请求必须带上第一轮 assistant 的 tool_calls 和 tool 结果
        List<Message> secondRequest = model.requests().get(1);
        assertEquals(4, secondRequest.size());
        assertEquals("tool", secondRequest.get(3).role());
        assertEquals("call_1", secondRequest.get(3).toolCallId());
    }

    @Test
    void unknownToolErrorIsFedBackToModel() {
        ScriptedChatModel model = new ScriptedChatModel();
        model.enqueue(toolCallResponse("call_1", "missing_tool", "{}"));
        model.enqueue(answerResponse("工具不可用，我直接回答"));

        AgentResult result = new Agent(model, newRegistry(), "你是助手", 5).run("试试");

        assertEquals("工具不可用，我直接回答", result.answer());
        Message toolMessage = result.transcript().get(3);
        assertEquals("tool", toolMessage.role());
        assertTrue(toolMessage.content().startsWith("ERROR: 未知工具"));
    }

    @Test
    void stopsWhenMaxStepsReached() {
        ScriptedChatModel model = new ScriptedChatModel();
        model.enqueue(toolCallResponse("call_1", "add", "{\"a\":1,\"b\":2}"));
        model.enqueue(toolCallResponse("call_2", "add", "{\"a\":3,\"b\":4}"));

        AgentResult result = new Agent(model, newRegistry(), "你是助手", 2).run("一直算");

        assertTrue(result.stoppedByLimit());
        assertNull(result.answer());
        assertEquals(2, result.steps());
    }

    private static ToolRegistry newRegistry() {
        Tool add = new Tool() {
            @Override
            public String name() {
                return "add";
            }

            @Override
            public String description() {
                return "两数相加";
            }

            @Override
            public JsonNode parameters() {
                return MAPPER.createObjectNode().put("type", "object");
            }

            @Override
            public String execute(JsonNode arguments) {
                return String.valueOf(arguments.get("a").asInt() + arguments.get("b").asInt());
            }
        };
        return new ToolRegistry(MAPPER).register(add);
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

    /** 脚本化模型：按顺序返回预设响应，并记录每次收到的消息。 */
    private static final class ScriptedChatModel implements ChatModel {
        private final Deque<ChatResponse> script = new ArrayDeque<>();
        private final List<List<Message>> requests = new ArrayList<>();

        void enqueue(ChatResponse response) {
            script.add(response);
        }

        List<List<Message>> requests() {
            return requests;
        }

        @Override
        public ChatResponse chat(List<Message> messages, List<ToolDefinition> tools) {
            requests.add(List.copyOf(messages));
            return script.removeFirst();
        }
    }
}
