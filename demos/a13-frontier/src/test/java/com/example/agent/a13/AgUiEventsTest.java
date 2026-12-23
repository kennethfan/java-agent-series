package com.example.agent.a13;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgUiEventsTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void encodesSseFramesAndReplaysTextAndToolArgs() throws Exception {
        List<AgUiEvents.Event> events = AgUiEvents.sampleRun("run-1", "thread-1",
                List.of("正在查询 ", "订单 ORD-1001"), "tc-1", "lookup_order",
                "{\"orderId\":\"ORD-1001\"}");
        assertEquals(List.of("RUN_STARTED", "TEXT_MESSAGE_START", "TEXT_MESSAGE_CONTENT",
                        "TEXT_MESSAGE_CONTENT", "TEXT_MESSAGE_END", "TOOL_CALL_START",
                        "TOOL_CALL_ARGS", "TOOL_CALL_END", "RUN_FINISHED"),
                events.stream().map(AgUiEvents.Event::type).toList());

        String sse = AgUiEvents.toSse(events, mapper);
        String[] frames = sse.split("\n\n");
        assertEquals(events.size(), frames.length);
        for (String frame : frames) {
            assertTrue(frame.startsWith("data: {"), frame);
            JsonNode json = mapper.readTree(frame.substring("data: ".length()));
            assertFalse(json.has("jsonrpc"));
            assertTrue(json.path("type").isTextual());
        }
        JsonNode first = mapper.readTree(frames[0].substring("data: ".length()));
        assertEquals("RUN_STARTED", first.path("type").asText());
        assertEquals("run-1", first.path("runId").asText());

        AgUiEvents.RunView view = AgUiEvents.replay(events);
        assertEquals("run-1", view.runId());
        assertEquals("thread-1", view.threadId());
        assertEquals("正在查询 订单 ORD-1001", view.text());
        assertTrue(view.finished());
        assertEquals("", view.error());
        assertEquals(1, view.toolCalls().size());
        assertEquals("lookup_order", view.toolCalls().get(0).toolCallName());
        assertEquals("{\"orderId\":\"ORD-1001\"}", view.toolCalls().get(0).arguments());
    }

    @Test
    void rejectsMalformedEventsAndCapturesRunError() {
        AgUiEvents.Event started = new AgUiEvents.Event("RUN_STARTED",
                Map.of("runId", "run-x", "threadId", "t-x"));
        AgUiEvents.Event contentTooEarly = new AgUiEvents.Event("TEXT_MESSAGE_CONTENT",
                Map.of("messageId", "m", "delta", "boom"));
        assertThrows(IllegalStateException.class,
                () -> AgUiEvents.replay(List.of(started, contentTooEarly)));

        AgUiEvents.Event error = new AgUiEvents.Event("RUN_ERROR", Map.of("message", "模型超时"));
        AgUiEvents.RunView view = AgUiEvents.replay(List.of(started, error));
        assertFalse(view.finished());
        assertEquals("模型超时", view.error());

        assertThrows(IllegalArgumentException.class, () -> new AgUiEvents.Event("X",
                Map.of("type", "覆盖")));
        assertThrows(IllegalArgumentException.class, () -> new AgUiEvents.Event("", Map.of("a", "b")));
        assertThrows(IllegalArgumentException.class, () -> AgUiEvents.sampleRun("r", "t",
                List.of(""), "tc", "tool", "{}"));
        java.util.Map<String, Object> nullValue = new java.util.LinkedHashMap<>();
        nullValue.put("k", null);
        assertThrows(IllegalArgumentException.class, () -> new AgUiEvents.Event("X", nullValue));
    }
}
