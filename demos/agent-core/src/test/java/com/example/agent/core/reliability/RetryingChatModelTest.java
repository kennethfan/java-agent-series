package com.example.agent.core.reliability;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.ModelCallException;
import com.example.agent.core.model.Message;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RetryingChatModelTest {

    @Test
    void retriesTransientFailuresWithCappedExponentialBackoff() {
        AtomicInteger calls = new AtomicInteger();
        List<Duration> sleeps = new ArrayList<>();
        ChatModel flaky = (messages, tools) -> {
            int attempt = calls.incrementAndGet();
            if (attempt < 3) {
                throw new ModelCallException(ModelCallException.Kind.SERVER_ERROR, "503");
            }
            return TimeLimitedChatModelTest.response("ok");
        };
        RetryPolicy policy = new RetryPolicy(4, Duration.ofMillis(100), 3.0,
                Duration.ofMillis(250));
        RetryingChatModel model = new RetryingChatModel(flaky, policy, sleeps::add);

        String answer = model.chat(List.of(Message.user("hi")), List.of())
                .firstMessage().content();

        assertEquals("ok", answer);
        assertEquals(3, calls.get());
        assertEquals(List.of(Duration.ofMillis(100), Duration.ofMillis(250)), sleeps);
        assertEquals(Duration.ofMillis(250), policy.backoffForAttempt(2));
        assertEquals(Duration.ofMillis(250), policy.backoffForAttempt(5));
    }

    @Test
    void failsFastOnNonRetryableErrorsAndStopsAfterMaxAttempts() {
        AtomicInteger calls = new AtomicInteger();
        ChatModel authError = (messages, tools) -> {
            calls.incrementAndGet();
            throw new ModelCallException(ModelCallException.Kind.AUTH_ERROR, "401");
        };
        RetryingChatModel noRetry = new RetryingChatModel(authError,
                new RetryPolicy(3, Duration.ofMillis(10), 2.0, Duration.ofMillis(50)),
                duration -> {
                    throw new AssertionError("不应等待");
                });
        assertThrows(ModelCallException.class,
                () -> noRetry.chat(List.of(Message.user("hi")), List.of()));
        assertEquals(1, calls.get());

        AtomicInteger transientCalls = new AtomicInteger();
        ChatModel always503 = (messages, tools) -> {
            transientCalls.incrementAndGet();
            throw new ModelCallException(ModelCallException.Kind.SERVER_ERROR, "503");
        };
        RetryingChatModel retry = new RetryingChatModel(always503,
                new RetryPolicy(3, Duration.ofMillis(10), 2.0, Duration.ofMillis(50)),
                duration -> {
                });
        assertThrows(ModelCallException.class,
                () -> retry.chat(List.of(Message.user("hi")), List.of()));
        assertEquals(3, transientCalls.get());
    }

    @Test
    void restoresInterruptFlagWhenRetrySleepInterrupted() {
        ChatModel alwaysTimeout = (messages, tools) -> {
            throw new ModelCallException(ModelCallException.Kind.TIMEOUT, "timeout");
        };
        RetryingChatModel model = new RetryingChatModel(alwaysTimeout,
                new RetryPolicy(2, Duration.ofMillis(10), 1.0, Duration.ofMillis(10)),
                duration -> {
                    throw new InterruptedException("stop");
                });
        try {
            assertThrows(ModelCallException.class,
                    () -> model.chat(List.of(Message.user("hi")), List.of()));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }
}
