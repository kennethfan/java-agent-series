package com.example.agent.core.reliability;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.Message;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CachingChatModelTest {

    @Test
    void cachesByMessagesAndToolsAndExpiresByTtl() {
        long[] now = {0L};
        AtomicInteger calls = new AtomicInteger();
        ChatModel delegate = (messages, tools) -> {
            calls.incrementAndGet();
            return TimeLimitedChatModelTest.response("answer-" + calls.get());
        };
        InMemoryResponseCache cache = new InMemoryResponseCache(2, Duration.ofSeconds(10),
                () -> now[0]);
        CachingChatModel model = new CachingChatModel(delegate, cache);

        String first = model.chat(List.of(Message.user("q1")), List.of())
                .firstMessage().content();
        String second = model.chat(List.of(Message.user("q1")), List.of())
                .firstMessage().content();
        assertEquals("answer-1", first);
        assertEquals("answer-1", second);
        assertEquals(1, calls.get());

        model.chat(List.of(Message.user("q2")), List.of());
        model.chat(List.of(Message.user("q3")), List.of());
        assertEquals(2, cache.size());
        assertEquals(3, calls.get());

        now[0] = 10_000_000_000L;
        assertNull(cache.get("missing"));
        model.chat(List.of(Message.user("q3")), List.of());
        assertEquals(4, calls.get());
    }
}
