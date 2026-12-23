package com.example.agent.core.reliability;

import com.example.agent.core.llm.ModelCallException;
import com.example.agent.core.model.Message;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelRouterTest {

    @Test
    void routesByUserInputLengthAndRejectsUnknownRoute() {
        Map<String, com.example.agent.core.llm.ChatModel> routes = new LinkedHashMap<>();
        routes.put("cheap", (messages, tools) ->
                TimeLimitedChatModelTest.response("cheap"));
        routes.put("strong", (messages, tools) ->
                TimeLimitedChatModelTest.response("strong"));
        ModelRouter router = new ModelRouter(routes,
                ModelRouter.byUserInputLength(10, "cheap", "strong"));

        assertEquals("cheap", router.chat(List.of(Message.user("短问题")), List.of())
                .firstMessage().content());
        assertEquals("strong", router.chat(
                        List.of(Message.user("这是一个明显超过十个字符的复杂问题")), List.of())
                .firstMessage().content());
        assertTrue(router.routeNames().contains("cheap"));
        assertEquals(2, router.routeNames().size());

        ModelRouter broken = new ModelRouter(routes, (messages, tools) -> "missing");
        ModelCallException ex = assertThrows(ModelCallException.class,
                () -> broken.chat(List.of(Message.user("hi")), List.of()));
        assertEquals(ModelCallException.Kind.CLIENT_ERROR, ex.kind());
    }
}
