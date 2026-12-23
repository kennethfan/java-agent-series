package com.example.agent.core.plan;

import com.example.agent.core.model.ToolCall;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoopDetectorTest {

    @Test
    void detectsRepeatedIdenticalCallsAfterWhitespaceNormalization() {
        LoopDetector detector = new LoopDetector(2);
        ToolCall first = new ToolCall("c1", "function",
                new ToolCall.Function("lookup_attractions", "{ \"city\": \"杭州\" }"));
        ToolCall second = new ToolCall("c2", "function",
                new ToolCall.Function("lookup_attractions", "{\"city\":\"杭州\"}"));
        ToolCall other = new ToolCall("c3", "function",
                new ToolCall.Function("lookup_attractions", "{\"city\":\"上海\"}"));

        assertFalse(detector.record(first));
        assertTrue(detector.record(second));
        assertFalse(detector.record(other));

        detector.reset();
        assertFalse(detector.record(first));
    }
}
