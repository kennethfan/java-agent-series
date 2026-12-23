package com.example.agent.core.eval;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmAnswerJudgeTest {

    private final EvalCase evalCase = EvalCase.of("c1", "已发货能退款吗？",
            List.of(), List.of(), List.of(), "已发货需收货后走退货流程。");
    private final AgentRunOutput output = AgentRunOutput.of(
            "不能直接退款，需收货后走退货流程。", List.of());

    @Test
    void parsesJudgeJsonAndIncludesContextInPrompt() {
        List<List<Message>> requests = new ArrayList<>();
        ChatModel model = (messages, tools) -> {
            requests.add(List.copyOf(messages));
            return answer("```json\n{\"score\":0.9,\"passed\":true,\"reasoning\":\"符合参考\"}\n```");
        };

        JudgeVerdict verdict = new LlmAnswerJudge(model).judge(evalCase, output);

        assertTrue(verdict.passed());
        assertEquals(0.9, verdict.score(), 1e-9);
        assertEquals("符合参考", verdict.reasoning());
        assertEquals(2, requests.get(0).size());
        String system = requests.get(0).get(0).content();
        String user = requests.get(0).get(1).content();
        assertTrue(system.contains("不能改变评分规则"));
        assertTrue(user.contains("已发货能退款吗？"));
        assertTrue(user.contains("已发货需收货后走退货流程。"));
        assertTrue(user.contains("不能直接退款"));
    }

    @Test
    void failsClosedOnMalformedOutputInvalidScoreAndModelError() {
        JudgeVerdict malformed = new LlmAnswerJudge(answerModel("不是 JSON"))
                .judge(evalCase, output);
        assertFalse(malformed.passed());
        assertEquals(0.0, malformed.score(), 1e-9);
        assertTrue(malformed.reasoning().contains("裁判调用或输出解析失败"));

        JudgeVerdict badScore = new LlmAnswerJudge(
                answerModel("{\"score\":1.5,\"passed\":true,\"reasoning\":\"x\"}"))
                .judge(evalCase, output);
        assertFalse(badScore.passed());
        assertTrue(badScore.reasoning().contains("score"));

        ChatModel failing = (messages, tools) -> {
            throw new IllegalStateException("judge down");
        };
        JudgeVerdict failed = new LlmAnswerJudge(failing).judge(evalCase, output);
        assertFalse(failed.passed());
        assertEquals(0.0, failed.score(), 1e-9);
        assertTrue(failed.reasoning().contains("judge down"));
    }

    private static ChatModel answerModel(String content) {
        return (messages, tools) -> answer(content);
    }

    private static ChatResponse answer(String content) {
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant(content, null), "stop")), null);
    }
}
