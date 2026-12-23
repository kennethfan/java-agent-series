package com.example.agent.core.plan;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmPlannerTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void parsesFencedJsonPlanAndSendsGoal() {
        List<List<Message>> requests = new ArrayList<>();
        ChatModel model = (messages, tools) -> {
            requests.add(List.copyOf(messages));
            return answer("```json\n{\"steps\":[\"查询杭州景点\",\"估算三天预算\"]}\n```");
        };

        Plan plan = new LlmPlanner(model, mapper).plan("规划杭州三天行程");

        assertEquals("规划杭州三天行程", plan.goal());
        assertEquals(2, plan.steps().size());
        assertEquals(1, plan.steps().get(0).index());
        assertEquals("查询杭州景点", plan.steps().get(0).objective());
        assertEquals("估算三天预算", plan.steps().get(1).objective());
        assertTrue(requests.get(0).get(1).content().contains("规划杭州三天行程"));
    }

    @Test
    void rejectsEmptyOrMalformedPlan() {
        assertThrows(IllegalArgumentException.class,
                () -> new LlmPlanner(answerModel("{\"steps\":[]}"), mapper).plan("目标"));
        assertThrows(IllegalArgumentException.class,
                () -> new LlmPlanner(answerModel("不是 JSON"), mapper).plan("目标"));
        assertThrows(IllegalArgumentException.class,
                () -> new LlmPlanner(answerModel("{\"steps\":[\" \"]}"), mapper).plan("目标"));
    }

    private static ChatModel answerModel(String content) {
        return (messages, tools) -> answer(content);
    }

    private static ChatResponse answer(String content) {
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant(content, null), "stop")), null);
    }
}
