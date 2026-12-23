package com.example.agent.core.tool;

import com.example.agent.core.annotation.AgentTool;
import com.example.agent.core.annotation.AgentToolParam;
import com.example.agent.core.model.ToolCall;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnnotatedToolFactoryTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void generatesSchemaDescriptionAndRiskAttributes() {
        List<AnnotatedTool> tools = AnnotatedToolFactory.from(new DemoBean(), MAPPER);
        assertEquals(List.of("add", "boom", "refund"),
                tools.stream().map(AnnotatedTool::name).toList());

        AnnotatedTool add = byName(tools, "add");
        JsonNode schema = add.parameters();
        assertEquals("object", schema.path("type").asText());
        assertEquals("integer", schema.path("properties").path("a").path("type").asText());
        assertEquals("第一个加数", schema.path("properties").path("a").path("description").asText());
        assertEquals(List.of("a", "b"), texts(schema.path("required")));
        assertEquals("两个整数相加", add.description());
        assertEquals(SideEffect.READ_ONLY, add.sideEffect());
        assertTrue(add.idempotent());
    }

    @Test
    void optionalEnumParameterIsDescribedAndCanBeOmitted() throws Exception {
        AnnotatedTool refund = byName(AnnotatedToolFactory.from(new DemoBean()), "refund");
        JsonNode schema = refund.parameters();
        JsonNode reason = schema.path("properties").path("reason");
        assertEquals("string", reason.path("type").asText());
        assertEquals(List.of("CUSTOMER_REQUEST", "DAMAGED"), texts(reason.path("enum")));
        assertEquals(List.of("order_id"), texts(schema.path("required")));

        JsonNode first = MAPPER.readTree(
                refund.execute(MAPPER.readTree("{\"order_id\":\"A1001\",\"reason\":\"DAMAGED\"}")));
        assertEquals("A1001", first.path("orderId").asText());
        assertEquals("DAMAGED", first.path("reason").asText());

        JsonNode second = MAPPER.readTree(
                refund.execute(MAPPER.readTree("{\"order_id\":\"A1001\"}")));
        assertEquals("UNSPECIFIED", second.path("reason").asText());
    }

    @Test
    void rejectsMissingWrongTypeUnknownFieldAndInvalidEnum() {
        AnnotatedTool add = byName(AnnotatedToolFactory.from(new DemoBean()), "add");

        IllegalArgumentException e1 = assertThrows(IllegalArgumentException.class,
                () -> add.execute(node("{\"a\":1}")));
        assertTrue(e1.getMessage().contains("缺少必填参数 b"));

        IllegalArgumentException e2 = assertThrows(IllegalArgumentException.class,
                () -> add.execute(node("{\"a\":\"1\",\"b\":2}")));
        assertTrue(e2.getMessage().contains("参数 a 期望类型 integer"));

        IllegalArgumentException e3 = assertThrows(IllegalArgumentException.class,
                () -> add.execute(node("{\"a\":1,\"b\":2,\"c\":3}")));
        assertTrue(e3.getMessage().contains("未知参数 c"));

        AnnotatedTool refund = byName(AnnotatedToolFactory.from(new DemoBean()), "refund");
        IllegalArgumentException e4 = assertThrows(IllegalArgumentException.class,
                () -> refund.execute(node("{\"order_id\":\"A1001\",\"reason\":\"NOPE\"}")));
        assertTrue(e4.getMessage().contains("CUSTOMER_REQUEST"));
        assertTrue(e4.getMessage().contains("DAMAGED"));
    }

    @Test
    void exceptionFromToolMethodIsPropagated() {
        AnnotatedTool boom = byName(AnnotatedToolFactory.from(new DemoBean()), "boom");
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> boom.execute(node("{\"message\":\"x\"}")));
        assertTrue(ex.getMessage().contains("炸了: x"));
    }

    @Test
    void registryWrapsValidationErrorAsModelVisibleText() {
        ToolRegistry registry = new ToolRegistry(MAPPER);
        Map<String, AnnotatedTool> tools = AnnotatedToolFactory.from(new DemoBean()).stream()
                .collect(Collectors.toMap(AnnotatedTool::name, Function.identity()));
        tools.values().forEach(registry::register);

        String result = registry.execute(new ToolCall("call_1", "function",
                new ToolCall.Function("add", "{\"a\":1}")));
        assertTrue(result.startsWith("ERROR: 工具执行失败"));
        assertTrue(result.contains("缺少必填参数 b"));
    }

    private static AnnotatedTool byName(List<AnnotatedTool> tools, String name) {
        return tools.stream().filter(tool -> tool.name().equals(name)).findFirst().orElseThrow();
    }

    private static JsonNode node(String json) {
        try {
            return MAPPER.readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> texts(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false)
                .map(JsonNode::asText).toList();
    }

    enum Reason { CUSTOMER_REQUEST, DAMAGED }

    record Refund(String orderId, String reason) {
    }

    static class DemoBean {
        @AgentTool(name = "add", description = "两个整数相加",
                sideEffect = SideEffect.READ_ONLY, idempotent = true)
        int add(@AgentToolParam(name = "a", description = "第一个加数") int a,
                @AgentToolParam(name = "b", description = "第二个加数") int b) {
            return a + b;
        }

        @AgentTool(name = "refund", description = "计算退款金额",
                sideEffect = SideEffect.READ_ONLY, idempotent = true)
        Refund refund(@AgentToolParam(name = "order_id", description = "订单号") String orderId,
                      @AgentToolParam(name = "reason", description = "退款原因", required = false) Reason reason) {
            return new Refund(orderId, reason == null ? "UNSPECIFIED" : reason.name());
        }

        @AgentTool(name = "boom", description = "故意抛异常")
        String boom(@AgentToolParam(name = "message", description = "消息") String message) {
            throw new IllegalStateException("炸了: " + message);
        }
    }
}
