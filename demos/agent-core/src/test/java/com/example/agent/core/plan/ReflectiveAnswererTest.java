package com.example.agent.core.plan;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReflectiveAnswererTest {

    @Test
    void revisesOnceAfterFailedReview() {
        List<List<Message>> modelRequests = new ArrayList<>();
        ChatModel model = (messages, tools) -> {
            modelRequests.add(List.copyOf(messages));
            return answer("修订后的回答：补上天气。");
        };
        AtomicInteger reflectCount = new AtomicInteger();
        Reflector reflector = (goal, draft, evidence) -> {
            if (reflectCount.incrementAndGet() == 1) {
                return new Reflector.Reflection(false, List.of("缺少天气"));
            }
            return new Reflector.Reflection(true, List.of());
        };

        ReflectiveAnswerer.Result result = new ReflectiveAnswerer(model, reflector, 1)
                .answer("规划杭州行程", "草稿回答", List.of("步骤1：天气多云"));

        assertEquals("修订后的回答：补上天气。", result.answer());
        assertEquals(2, result.rounds());
        assertTrue(result.finalReflection().passed());
        assertEquals(1, modelRequests.size());
        assertTrue(modelRequests.get(0).get(1).content().contains("缺少天气"));
        assertEquals(2, reflectCount.get());
    }

    @Test
    void returnsDraftImmediatelyWhenReviewPasses() {
        ChatModel model = (messages, tools) -> {
            throw new AssertionError("评审通过时不应调用修订模型");
        };
        Reflector reflector = (goal, draft, evidence) ->
                new Reflector.Reflection(true, List.of());

        ReflectiveAnswerer.Result result = new ReflectiveAnswerer(model, reflector, 1)
                .answer("目标", "一次通过的回答", List.of());

        assertEquals("一次通过的回答", result.answer());
        assertEquals(1, result.rounds());
        assertTrue(result.finalReflection().passed());
    }

    @Test
    void stopsAfterMaxRevisionsWithOutstandingIssues() {
        ChatModel model = (messages, tools) -> answer("修订后的回答");
        Reflector reflector = (goal, draft, evidence) ->
                new Reflector.Reflection(false, List.of("仍缺少预算"));

        ReflectiveAnswerer.Result result = new ReflectiveAnswerer(model, reflector, 1)
                .answer("目标", "草稿", List.of());

        assertEquals("修订后的回答", result.answer());
        assertEquals(2, result.rounds());
        assertFalse(result.finalReflection().passed());
        assertEquals(List.of("仍缺少预算"), result.finalReflection().issues());
    }

    private static ChatResponse answer(String content) {
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant(content, null), "stop")), null);
    }
}
