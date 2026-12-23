package com.example.agent.a02;

import com.example.agent.core.agent.Agent;
import com.example.agent.core.agent.AgentResult;
import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import com.example.agent.core.tool.AnnotatedTool;
import com.example.agent.core.tool.AnnotatedToolFactory;
import com.example.agent.core.tool.SideEffect;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderToolsAgentTest {

    @Test
    void readOnlyAnnotatedToolsRunInsideAgentLoop() {
        ToolRegistry registry = new ToolRegistry(new ObjectMapper());
        AnnotatedToolFactory.from(new OrderTools()).forEach(registry::register);

        Deque<ChatResponse> script = new ArrayDeque<>();
        script.add(toolCallsResponse(
                new ToolCall("call_1", "function",
                        new ToolCall.Function("get_order_status", "{\"order_id\":\"A1001\"}")),
                new ToolCall("call_2", "function",
                        new ToolCall.Function("calculate_refund",
                                "{\"order_id\":\"A1001\",\"reason\":\"DAMAGED\"}"))));
        script.add(answerResponse("订单 A1001 已支付，可退款 199.00 元。"));
        ChatModel model = (messages, tools) -> script.removeFirst();

        AgentResult result = new Agent(model, registry, "你是订单助手。", 5)
                .run("查询 A1001 并计算 DAMAGED 退款");

        assertEquals("订单 A1001 已支付，可退款 199.00 元。", result.answer());
        assertEquals(2, result.steps());
        List<Message> toolMessages = result.transcript().stream()
                .filter(message -> "tool".equals(message.role())).toList();
        assertEquals(2, toolMessages.size());
        assertEquals("call_1", toolMessages.get(0).toolCallId());
        assertTrue(toolMessages.get(0).content().contains("\"status\":\"PAID\""));
        assertEquals("call_2", toolMessages.get(1).toolCallId());
        assertTrue(toolMessages.get(1).content().contains("\"refundableAmount\":199.00"));
        assertTrue(toolMessages.get(1).content().contains("\"reason\":\"DAMAGED\""));
    }

    @Test
    void writeToolIsNotIdempotentAndSchemaRequiresParams() {
        List<AnnotatedTool> tools = AnnotatedToolFactory.from(new OrderTools());
        AnnotatedTool cancel = tools.stream()
                .filter(tool -> tool.name().equals("cancel_order"))
                .findFirst().orElseThrow();

        assertEquals(SideEffect.WRITE, cancel.sideEffect());
        assertFalse(cancel.idempotent());
        assertEquals("string",
                cancel.parameters().path("properties").path("order_id").path("type").asText());
        assertTrue(cancel.parameters().path("required").toString().contains("order_id"));
    }

    @Test
    void unknownOrderBecomesErrorToolMessage() {
        ToolRegistry registry = new ToolRegistry(new ObjectMapper());
        AnnotatedToolFactory.from(new OrderTools()).forEach(registry::register);

        Deque<ChatResponse> script = new ArrayDeque<>();
        script.add(toolCallsResponse(
                new ToolCall("call_1", "function",
                        new ToolCall.Function("get_order_status", "{\"order_id\":\"X9999\"}"))));
        script.add(answerResponse("未找到订单 X9999。"));
        ChatModel model = (messages, tools) -> script.removeFirst();

        AgentResult result = new Agent(model, registry, "你是订单助手。", 5)
                .run("查询 X9999");
        Message toolMessage = result.transcript().stream()
                .filter(message -> "tool".equals(message.role())).findFirst().orElseThrow();
        assertTrue(toolMessage.content().startsWith("ERROR: 工具执行失败"));
        assertTrue(toolMessage.content().contains("订单不存在"));
    }

    private static ChatResponse toolCallsResponse(ToolCall... calls) {
        Message message = Message.assistant("", List.of(calls));
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, message, "tool_calls")), null);
    }

    private static ChatResponse answerResponse(String content) {
        Message message = Message.assistant(content, null);
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, message, "stop")), null);
    }
}
