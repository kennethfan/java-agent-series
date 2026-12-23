package com.example.agent.core.plan;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 用模型做反思评审：只输出 JSON。评审结果无法解析时按“未通过”处理（fail-closed）。
 */
public final class LlmReflector implements Reflector {

    private final ChatModel model;
    private final ObjectMapper mapper;
    private final ExecutionBudget budget;

    public LlmReflector(ChatModel model) {
        this(model, new ObjectMapper(), null);
    }

    public LlmReflector(ChatModel model, ObjectMapper mapper) {
        this(model, mapper, null);
    }

    public LlmReflector(ChatModel model, ObjectMapper mapper, ExecutionBudget budget) {
        this.model = Objects.requireNonNull(model, "model");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.budget = budget;
    }

    @Override
    public Reflection reflect(String goal, String draftAnswer, List<String> evidence) {
        StringBuilder evidenceText = new StringBuilder();
        if (evidence != null) {
            for (int i = 0; i < evidence.size(); i++) {
                evidenceText.append(i + 1).append(". ").append(evidence.get(i)).append('\n');
            }
        }
        List<Message> messages = List.of(
                Message.system("你是回答评审员。检查草稿是否完成目标、是否只依据给定步骤结果、"
                        + "是否有遗漏、编造或自相矛盾。只输出 JSON，不要 Markdown，不要解释。"
                        + "格式：{\"passed\":true,\"issues\":[]}"),
                Message.user("目标：" + goal
                        + "\n\n步骤结果：\n" + (evidenceText.length() == 0 ? "（无）" : evidenceText)
                        + "\n草稿回答：\n" + (draftAnswer == null ? "" : draftAnswer)));
        if (budget != null) {
            budget.recordModelCall(messages);
        }
        ChatResponse response = model.chat(messages, List.of());
        String content = response.firstMessage().content();
        try {
            JsonNode root = JsonReplies.parseObject(mapper, content);
            boolean passed = root.path("passed").asBoolean(false);
            List<String> issues = new ArrayList<>();
            JsonNode issuesNode = root.path("issues");
            if (issuesNode.isArray()) {
                for (JsonNode issue : issuesNode) {
                    if (issue.isTextual() && !issue.asText().isBlank()) {
                        issues.add(issue.asText().trim());
                    }
                }
            }
            if (!passed && issues.isEmpty()) {
                issues.add("评审未通过，但未给出具体问题");
            }
            return new Reflection(passed, List.copyOf(issues));
        } catch (IllegalArgumentException e) {
            return new Reflection(false, List.of("评审输出无法解析: " + e.getMessage()));
        }
    }
}
