package com.example.agent.core.plan;

import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmReflectorTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void parsesPassAndFailReflections() {
        var failing = new LlmReflector((messages, tools) -> {
            assertTrue(messages.get(1).content().contains("缺少天气"));
            assertTrue(messages.get(1).content().contains("步骤结果"));
            return answer("{\"passed\":false,\"issues\":[\"缺少天气\",\"预算未说明\"]}");
        }, mapper);

        Reflector.Reflection failed = failing.reflect("规划行程", "草稿：缺少天气",
                List.of("已查预算"));
        assertFalse(failed.passed());
        assertEquals(List.of("缺少天气", "预算未说明"), failed.issues());

        var passing = new LlmReflector((messages, tools) ->
                answer("```json\n{\"passed\":true,\"issues\":[]}\n```"), mapper);
        Reflector.Reflection passed = passing.reflect("目标", "草稿", List.of());
        assertTrue(passed.passed());
        assertTrue(passed.issues().isEmpty());
    }

    @Test
    void malformedReviewFailsClosed() {
        var reflector = new LlmReflector((messages, tools) ->
                answer("我觉得不错"), mapper);
        Reflector.Reflection result = reflector.reflect("目标", "草稿", List.of());
        assertFalse(result.passed());
        assertTrue(result.issues().get(0).contains("评审输出无法解析"));
    }

    private static ChatResponse answer(String content) {
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant(content, null), "stop")), null);
    }
}
