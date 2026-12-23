package com.example.agent.core.obs;

import com.example.agent.core.context.HeuristicTokenEstimator;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.tool.Tool;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ObservedTelemetryTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final HeuristicTokenEstimator estimator = new HeuristicTokenEstimator();

    @Test
    void recordsChatAndToolSpansWithGenAiAttributesAndMetrics() throws Exception {
        TraceRecorder recorder = new TraceRecorder();
        ChatResponse response = new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant("你好", null), "stop")),
                new ChatResponse.Usage(12, 5, 17));
        ObservedChatModel model = new ObservedChatModel(
                (messages, tools) -> response, recorder, estimator, "deepseek", "deepseek-chat");

        model.chat(List.of(Message.user("hi")), List.of());
        new ObservedTool(tool("lookup_order", args -> "ok"), recorder)
                .execute(mapper.readTree("{}"));

        List<TraceSpan> spans = recorder.spans();
        assertEquals(2, spans.size());

        TraceSpan chat = spans.stream()
                .filter(span -> span.kind() == TraceSpan.Kind.CHAT).findFirst().orElseThrow();
        assertEquals("chat deepseek-chat", chat.name());
        assertEquals("chat", chat.attributes().get(GenAiSemconv.OPERATION_NAME));
        assertEquals("deepseek", chat.attributes().get(GenAiSemconv.PROVIDER_NAME));
        assertEquals("deepseek-chat", chat.attributes().get(GenAiSemconv.REQUEST_MODEL));
        assertEquals(12L, ((Number) chat.attributes().get(GenAiSemconv.USAGE_INPUT_TOKENS)).longValue());
        assertEquals(5L, ((Number) chat.attributes().get(GenAiSemconv.USAGE_OUTPUT_TOKENS)).longValue());
        assertEquals(Boolean.FALSE, chat.attributes().get("gen_ai.usage.estimated"));

        TraceSpan tool = spans.stream()
                .filter(span -> span.kind() == TraceSpan.Kind.TOOL).findFirst().orElseThrow();
        assertEquals("execute_tool lookup_order", tool.name());
        assertEquals("execute_tool", tool.attributes().get(GenAiSemconv.OPERATION_NAME));
        assertEquals("lookup_order", tool.attributes().get(GenAiSemconv.TOOL_NAME));

        TraceMetrics.Summary summary = TraceMetrics.summarize(spans);
        assertEquals(2, summary.spanCount());
        assertEquals(0, summary.errorCount());
        assertEquals(1, summary.modelCalls());
        assertEquals(1, summary.toolCalls());
        assertEquals(12, summary.inputTokens());
        assertEquals(5, summary.outputTokens());
        assertEquals(17, summary.totalTokens());
        assertEquals((12 * 1.0 + 5 * 2.0) / 1_000_000.0,
                summary.estimatedCostUsd(1.0, 2.0), 1e-12);
    }

    @Test
    void fallsBackToEstimatorAndMarksErrorsForChatAndTool() throws Exception {
        TraceRecorder recorder = new TraceRecorder();
        ChatResponse noUsage = new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant("你好世界", null), "stop")), null);
        ObservedChatModel model = new ObservedChatModel(
                (messages, tools) -> noUsage, recorder, estimator, "fake", "m1");
        model.chat(List.of(Message.user("你好")), List.of());

        TraceSpan chat = recorder.spans().get(0);
        assertEquals(Boolean.TRUE, chat.attributes().get("gen_ai.usage.estimated"));
        assertTrue(((Number) chat.attributes().get(GenAiSemconv.USAGE_INPUT_TOKENS)).longValue() > 0);
        assertTrue(((Number) chat.attributes().get(GenAiSemconv.USAGE_OUTPUT_TOKENS)).longValue() > 0);
        assertTrue(chat.durationNanos() >= 0);

        ObservedChatModel failingModel = new ObservedChatModel(
                (messages, tools) -> {
                    throw new IllegalStateException("模型超时");
                }, recorder, estimator, "fake", "m1");
        assertThrows(IllegalStateException.class,
                () -> failingModel.chat(List.of(Message.user("hi")), List.of()));

        Tool failingTool = tool("bad_tool", args -> {
            throw new IllegalArgumentException("参数非法");
        });
        ObservedTool observedTool = new ObservedTool(failingTool, recorder);
        assertThrows(IllegalArgumentException.class,
                () -> observedTool.execute(mapper.readTree("{}")));

        List<TraceSpan> spans = recorder.spans();
        TraceSpan failedChat = spans.stream()
                .filter(span -> span.kind() == TraceSpan.Kind.CHAT
                        && span.status() == TraceSpan.Status.ERROR)
                .findFirst().orElseThrow();
        assertEquals("IllegalStateException", failedChat.errorType());
        assertEquals("模型超时", failedChat.attributes().get(GenAiSemconv.ERROR_MESSAGE));

        TraceSpan failedTool = spans.stream()
                .filter(span -> span.kind() == TraceSpan.Kind.TOOL
                        && span.status() == TraceSpan.Status.ERROR)
                .findFirst().orElseThrow();
        assertEquals("IllegalArgumentException", failedTool.errorType());
        assertEquals("参数非法", failedTool.attributes().get(GenAiSemconv.ERROR_MESSAGE));

        TraceMetrics.Summary summary = TraceMetrics.summarize(spans);
        assertEquals(3, summary.spanCount());
        assertEquals(2, summary.errorCount());
        assertEquals(2, summary.modelCalls());
        assertEquals(1, summary.toolCalls());
    }

    private Tool tool(String name, Function<JsonNode, String> body) {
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
                return body.apply(arguments);
            }
        };
    }
}
