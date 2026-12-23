package com.example.agent.a11.springai;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpringAiBridgeTest {

    @Test
    void mapsSystemAndUserPromptAndReadsAssistantText() {
        List<Prompt> captured = new ArrayList<>();
        org.springframework.ai.chat.model.ChatModel fake = new org.springframework.ai.chat.model.ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                captured.add(prompt);
                return new ChatResponse(List.of(
                        new Generation(new AssistantMessage("spring-ai 回答"))));
            }

            @Override
            public Flux<ChatResponse> stream(Prompt prompt) {
                return Flux.empty();
            }
        };

        String answer = new SpringAiBridge(fake).ask("你是售后客服", "退款政策？");

        assertEquals("spring-ai 回答", answer);
        assertEquals(1, captured.size());
        Prompt prompt = captured.get(0);
        assertEquals(2, prompt.getInstructions().size());
        assertTrue(prompt.getContents().contains("你是售后客服"));
        assertTrue(prompt.getContents().contains("退款政策？"));
        assertThrows(IllegalArgumentException.class,
                () -> new SpringAiBridge(fake).ask("sys", " "));
    }
}
