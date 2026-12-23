package com.example.agent.core.plan;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;

import java.util.List;
import java.util.Objects;

/**
 * 生成草稿 → 评审 → 不通过则按问题修订，最多修订 maxRevisions 次。
 * 每轮评审与每次修订都会产生一次模型调用，应计入任务预算。
 */
public final class ReflectiveAnswerer {

    public record Result(String answer, int rounds, Reflector.Reflection finalReflection) {
    }

    private final ChatModel model;
    private final Reflector reflector;
    private final int maxRevisions;
    private final ExecutionBudget budget;

    public ReflectiveAnswerer(ChatModel model, Reflector reflector, int maxRevisions) {
        this(model, reflector, maxRevisions, null);
    }

    public ReflectiveAnswerer(ChatModel model, Reflector reflector, int maxRevisions,
                              ExecutionBudget budget) {
        if (maxRevisions < 0) {
            throw new IllegalArgumentException("maxRevisions 必须 >= 0");
        }
        this.model = Objects.requireNonNull(model, "model");
        this.reflector = Objects.requireNonNull(reflector, "reflector");
        this.maxRevisions = maxRevisions;
        this.budget = budget;
    }

    public Result answer(String goal, String draftAnswer, List<String> evidence) {
        List<String> safeEvidence = evidence == null ? List.of() : List.copyOf(evidence);
        String current = draftAnswer == null ? "" : draftAnswer;
        int rounds = 0;
        while (true) {
            Reflector.Reflection reflection = reflector.reflect(goal, current, safeEvidence);
            rounds++;
            if (reflection.passed() || rounds > maxRevisions) {
                return new Result(current, rounds, reflection);
            }
            current = revise(goal, current, reflection.issues(), safeEvidence);
        }
    }

    private String revise(String goal, String current, List<String> issues, List<String> evidence) {
        StringBuilder evidenceText = new StringBuilder();
        for (int i = 0; i < evidence.size(); i++) {
            evidenceText.append(i + 1).append(". ").append(evidence.get(i)).append('\n');
        }
        String issueText = (issues == null || issues.isEmpty())
                ? "未提供具体问题" : String.join("；", issues);
        List<Message> messages = List.of(
                Message.system("你是回答修订助手。只根据步骤结果修正草稿，不要编造；"
                        + "只输出修订后的最终回答，不要解释。"),
                Message.user("目标：" + goal
                        + "\n\n步骤结果：\n" + (evidenceText.length() == 0 ? "（无）" : evidenceText)
                        + "\n评审问题：" + issueText
                        + "\n当前回答：\n" + current));
        if (budget != null) {
            budget.recordModelCall(messages);
        }
        ChatResponse response = model.chat(messages, List.of());
        String content = response.firstMessage().content();
        return content == null ? current : content.trim();
    }
}
