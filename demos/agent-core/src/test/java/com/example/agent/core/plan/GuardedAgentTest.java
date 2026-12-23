package com.example.agent.core.plan;

import com.example.agent.core.context.HeuristicTokenEstimator;
import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import com.example.agent.core.tool.Tool;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GuardedAgentTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void completesWithToolCallAndReturnsAnswer() {
        ToolRegistry registry = new ToolRegistry(mapper).register(tool("lookup"));
        Deque<ChatResponse> script = new ArrayDeque<>(List.of(
                toolCallResponse("lookup", "{\"city\":\"杭州\"}"),
                answerResponse("推荐西湖。")));
        ChatModel model = (messages, tools) -> script.removeFirst();

        GuardedAgent agent = new GuardedAgent(model, registry, "sys",
                generousBudget(), new LoopDetector(3));
        GuardedAgent.RunResult result = agent.run("查询杭州景点");

        assertTrue(result.succeeded());
        assertEquals(GuardedAgent.StopReason.COMPLETED, result.stopReason());
        assertEquals("推荐西湖。", result.answer());
        assertEquals(2, result.steps());
        assertTrue(result.transcript().stream()
                .anyMatch(m -> "tool".equals(m.role()) && m.content().contains("lookup")));
        assertTrue(script.isEmpty());
    }

    @Test
    void stopsWhenIdenticalToolCallRepeats() {
        ToolRegistry registry = new ToolRegistry(mapper).register(tool("lookup"));
        ChatResponse repeated = toolCallResponse("lookup", "{\"city\":\"杭州\"}");
        ChatModel model = (messages, tools) -> repeated;

        GuardedAgent agent = new GuardedAgent(model, registry, "sys",
                generousBudget(), new LoopDetector(2));
        GuardedAgent.RunResult result = agent.run("查询");

        assertEquals(GuardedAgent.StopReason.LOOP_DETECTED, result.stopReason());
        assertFalse(result.succeeded());
        assertEquals(2, result.steps());
        long toolMessages = result.transcript().stream()
                .filter(m -> "tool".equals(m.role())).count();
        assertEquals(1, toolMessages);
    }

    @Test
    void stopsAtModelCallLimitBeforeNextCall() {
        ToolRegistry registry = new ToolRegistry(mapper).register(tool("lookup"));
        Deque<ChatResponse> script = new ArrayDeque<>(List.of(
                toolCallResponse("lookup", "{\"city\":\"杭州\"}"),
                answerResponse("不应到达")));
        ChatModel model = (messages, tools) -> script.removeFirst();

        GuardedAgent agent = new GuardedAgent(model, registry, "sys",
                new ExecutionBudget(1, 10, 10000, new HeuristicTokenEstimator()),
                new LoopDetector(3));
        GuardedAgent.RunResult result = agent.run("查询");

        assertEquals(GuardedAgent.StopReason.MODEL_CALL_LIMIT, result.stopReason());
        assertNull(result.answer());
        assertEquals(1, result.steps());
        assertFalse(script.isEmpty());
    }

    private static ExecutionBudget generousBudget() {
        return new ExecutionBudget(10, 10, 10000, new HeuristicTokenEstimator());
    }

    private Tool tool(String name) {
        return new Tool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return "测试工具";
            }

            @Override
            public JsonNode parameters() {
                ObjectNode schema = mapper.createObjectNode();
                schema.put("type", "object");
                schema.putObject("properties");
                return schema;
            }

            @Override
            public String execute(JsonNode arguments) {
                return name + " 执行结果: " + arguments;
            }
        };
    }

    private static ChatResponse toolCallResponse(String name, String args) {
        ToolCall call = new ToolCall("call_1", "function", new ToolCall.Function(name, args));
        Message assistant = Message.assistant(null, List.of(call));
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, assistant, "tool_calls")), null);
    }

    private static ChatResponse answerResponse(String content) {
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant(content, null), "stop")), null);
    }
}
