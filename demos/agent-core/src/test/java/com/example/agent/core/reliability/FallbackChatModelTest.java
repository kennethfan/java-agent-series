package com.example.agent.core.reliability;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.ModelCallException;
import com.example.agent.core.model.Message;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FallbackChatModelTest {

    @Test
    void fallsBackOnAvailabilityFailureButNotOnAuthError() {
        AtomicInteger primaryCalls = new AtomicInteger();
        AtomicInteger fallbackCalls = new AtomicInteger();
        ChatModel failing = (messages, tools) -> {
            primaryCalls.incrementAndGet();
            throw new ModelCallException(ModelCallException.Kind.SERVER_ERROR, "503");
        };
        ChatModel backup = (messages, tools) -> {
            fallbackCalls.incrementAndGet();
            return TimeLimitedChatModelTest.response("backup");
        };
        FallbackChatModel model = new FallbackChatModel(failing, backup);

        String answer = model.chat(List.of(Message.user("hi")), List.of())
                .firstMessage().content();

        assertEquals("backup", answer);
        assertEquals(1, primaryCalls.get());
        assertEquals(1, fallbackCalls.get());

        ChatModel authFailing = (messages, tools) -> {
            throw new ModelCallException(ModelCallException.Kind.AUTH_ERROR, "401");
        };
        FallbackChatModel strict = new FallbackChatModel(authFailing, backup);
        assertThrows(ModelCallException.class,
                () -> strict.chat(List.of(Message.user("hi")), List.of()));
        assertEquals(1, fallbackCalls.get());
    }

    @Test
    void defaultFallbackRecognizesCircuitOpen() {
        assertTrue(FallbackChatModel.defaultFallbackOn(
                new ModelCallException(ModelCallException.Kind.CIRCUIT_OPEN, "open")));
        assertTrue(FallbackChatModel.defaultFallbackOn(
                new ModelCallException(ModelCallException.Kind.RATE_LIMITED, "429")));
    }
}
