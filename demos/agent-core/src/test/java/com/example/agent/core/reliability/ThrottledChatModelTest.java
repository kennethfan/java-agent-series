package com.example.agent.core.reliability;

import com.example.agent.core.llm.ModelCallException;
import com.example.agent.core.model.Message;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThrottledChatModelTest {

    @Test
    void tokenBucketRefillsOverTimeAndThrottleReleasesConcurrencyPermit() {
        long[] now = {0L};
        TokenBucketRateLimiter bucket = new TokenBucketRateLimiter(2, 1.0, () -> now[0]);
        ConcurrencyLimiter concurrency = new ConcurrencyLimiter(2);
        AtomicInteger calls = new AtomicInteger();
        ThrottledChatModel model = new ThrottledChatModel((messages, tools) -> {
            calls.incrementAndGet();
            return TimeLimitedChatModelTest.response("ok");
        }, bucket, concurrency);

        model.chat(List.of(Message.user("1")), List.of());
        model.chat(List.of(Message.user("2")), List.of());
        assertEquals(2, concurrency.availablePermits());

        ModelCallException limited = assertThrows(ModelCallException.class,
                () -> model.chat(List.of(Message.user("3")), List.of()));
        assertEquals(ModelCallException.Kind.RATE_LIMITED, limited.kind());
        assertEquals(2, calls.get());
        assertEquals(2, concurrency.availablePermits());

        now[0] = 1_000_000_000L;
        model.chat(List.of(Message.user("4")), List.of());
        assertEquals(3, calls.get());
        assertEquals(2, concurrency.availablePermits());
    }

    @Test
    void rejectsWhenConcurrencyPermitsExhaustedAndReleasesOnDelegateError() throws Exception {
        TokenBucketRateLimiter bucket = new TokenBucketRateLimiter(10, 10.0, () -> 0L);
        ConcurrencyLimiter concurrency = new ConcurrencyLimiter(1);
        ThrottledChatModel model = new ThrottledChatModel((messages, tools) -> {
            throw new IllegalStateException("boom");
        }, bucket, concurrency);

        assertThrows(IllegalStateException.class,
                () -> model.chat(List.of(Message.user("x")), List.of()));
        assertEquals(1, concurrency.availablePermits());

        assertTrue(concurrency.tryAcquire());
        ModelCallException busy = assertThrows(ModelCallException.class,
                () -> model.chat(List.of(Message.user("y")), List.of()));
        assertEquals(ModelCallException.Kind.RATE_LIMITED, busy.kind());
        assertTrue(busy.getMessage().contains("并发已满"));
        concurrency.release();
        assertEquals(1, concurrency.availablePermits());
        assertEquals(1, concurrency.maxConcurrent());

        assertTrue(concurrency.acquire(Duration.ofMillis(1)));
        concurrency.release();
    }
}
