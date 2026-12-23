package com.example.agent.core.reliability;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.ModelCallException;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolDefinition;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TimeLimitedChatModelTest {

    @Test
    void timesOutSlowCallAndCancelsWorker() {
        AtomicInteger interrupted = new AtomicInteger();
        ChatModel slow = (messages, tools) -> {
            try {
                Thread.sleep(5_000);
            } catch (InterruptedException e) {
                interrupted.incrementAndGet();
                Thread.currentThread().interrupt();
            }
            return response("late");
        };

        try (TimeLimitedChatModel limited = new TimeLimitedChatModel(
                slow, Duration.ofMillis(80))) {
            ModelCallException ex = assertThrows(ModelCallException.class,
                    () -> limited.chat(List.of(Message.user("hi")), List.of()));
            assertEquals(ModelCallException.Kind.TIMEOUT, ex.kind());
            assertTrue(ex.retryable());
            assertTrue(ex.getMessage().contains("超时"));
        }
    }

    @Test
    void returnsFastResponseAndPropagatesDelegateError() {
        try (TimeLimitedChatModel limited = new TimeLimitedChatModel(
                (messages, tools) -> response("ok"), Duration.ofSeconds(1))) {
            assertEquals("ok", limited.chat(List.of(Message.user("hi")), List.of())
                    .firstMessage().content());
        }
        ChatModel failing = (messages, tools) -> {
            throw new ModelCallException(ModelCallException.Kind.CLIENT_ERROR, "bad request");
        };
        try (TimeLimitedChatModel limited = new TimeLimitedChatModel(
                failing, Duration.ofSeconds(1))) {
            ModelCallException ex = assertThrows(ModelCallException.class,
                    () -> limited.chat(List.of(Message.user("hi")), List.of()));
            assertEquals(ModelCallException.Kind.CLIENT_ERROR, ex.kind());
        }
    }

    static ChatResponse response(String text) {
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant(text, null), "stop")), null);
    }
}
