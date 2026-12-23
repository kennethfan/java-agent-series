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
 * 用模型生成计划：要求模型只输出 JSON，解析失败 / 步骤数不合法时抛出明确异常。
 */
public final class LlmPlanner implements Planner {

    private static final int MAX_STEPS = 8;

    private final ChatModel model;
    private final ObjectMapper mapper;
    private final String systemPrompt;
    private final ExecutionBudget budget;

    public LlmPlanner(ChatModel model) {
        this(model, new ObjectMapper(), defaultSystemPrompt(), null);
    }

    public LlmPlanner(ChatModel model, ObjectMapper mapper) {
        this(model, mapper, defaultSystemPrompt(), null);
    }

    public LlmPlanner(ChatModel model, ObjectMapper mapper, ExecutionBudget budget) {
        this(model, mapper, defaultSystemPrompt(), budget);
    }

    LlmPlanner(ChatModel model, ObjectMapper mapper, String systemPrompt) {
        this(model, mapper, systemPrompt, null);
    }

    LlmPlanner(ChatModel model, ObjectMapper mapper, String systemPrompt, ExecutionBudget budget) {
        this.model = Objects.requireNonNull(model, "model");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.systemPrompt = systemPrompt;
        this.budget = budget;
    }

    private static String defaultSystemPrompt() {
        return "你是任务规划器。把目标拆解成 1 到 " + MAX_STEPS
                + " 个可独立执行的步骤，每个步骤是一句清晰的中文任务。"
                + "只输出 JSON，不要 Markdown，不要解释。格式：{\"steps\":[\"步骤1\",\"步骤2\"]}";
    }

    @Override
    public Plan plan(String goal) {
        if (goal == null || goal.isBlank()) {
            throw new IllegalArgumentException("目标不能为空");
        }
        List<Message> messages = List.of(
                Message.system(systemPrompt),
                Message.user("目标：" + goal.trim()));
        if (budget != null) {
            budget.recordModelCall(messages);
        }
        ChatResponse response = model.chat(messages, List.of());
        String content = response.firstMessage().content();

        JsonNode root = JsonReplies.parseObject(mapper, content);
        JsonNode stepsNode = root.path("steps");
        if (!stepsNode.isArray() || stepsNode.isEmpty() || stepsNode.size() > MAX_STEPS) {
            throw new IllegalArgumentException("计划必须包含 1 到 " + MAX_STEPS + " 个步骤");
        }
        List<PlanStep> steps = new ArrayList<>(stepsNode.size());
        for (int i = 0; i < stepsNode.size(); i++) {
            JsonNode item = stepsNode.get(i);
            if (!item.isTextual() || item.asText().isBlank()) {
                throw new IllegalArgumentException("计划步骤必须是非空字符串");
            }
            steps.add(new PlanStep(i + 1, item.asText().trim()));
        }
        return new Plan(goal.trim(), List.copyOf(steps));
    }
}
