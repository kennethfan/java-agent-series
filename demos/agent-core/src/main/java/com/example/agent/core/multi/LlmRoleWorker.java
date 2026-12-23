package com.example.agent.core.multi;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 用模型实现的角色 Worker：每个 Worker 有自己的系统提示词和角色边界，
 * 只读取发给自己的 AgentMessage，输出 JSON 决定完成、交接或失败。
 */
public final class LlmRoleWorker implements WorkerAgent {

    private final AgentCard card;
    private final Set<String> handoffTargets;
    private final String roleSystemPrompt;
    private final ChatModel model;
    private final ObjectMapper mapper;

    public LlmRoleWorker(AgentCard card, Set<String> handoffTargets,
                         String roleSystemPrompt, ChatModel model) {
        this(card, handoffTargets, roleSystemPrompt, model, new ObjectMapper());
    }

    LlmRoleWorker(AgentCard card, Set<String> handoffTargets, String roleSystemPrompt,
                  ChatModel model, ObjectMapper mapper) {
        this.card = Objects.requireNonNull(card, "card");
        if (roleSystemPrompt == null || roleSystemPrompt.isBlank()) {
            throw new IllegalArgumentException("roleSystemPrompt 不能为空");
        }
        if (model == null) {
            throw new IllegalArgumentException("model 不能为空");
        }
        Set<String> targets = new LinkedHashSet<>();
        if (handoffTargets != null) {
            for (String target : handoffTargets) {
                if (target == null || target.isBlank()) {
                    throw new IllegalArgumentException("handoffTarget 不能为空");
                }
                targets.add(target);
            }
        }
        this.handoffTargets = Collections.unmodifiableSet(targets);
        this.roleSystemPrompt = roleSystemPrompt;
        this.model = model;
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    @Override
    public AgentCard card() {
        return card;
    }

    @Override
    public WorkerResult handle(AgentMessage message) {
        Objects.requireNonNull(message, "message");
        String systemPrompt = buildSystemPrompt();
        String userPrompt = "任务ID：" + message.taskId()
                + "\n消息类型：" + message.type()
                + "\n来自：" + message.from()
                + "\n任务内容：\n" + message.content()
                + (message.attributes().isEmpty() ? "" : "\n附加属性：" + message.attributes());

        String content;
        try {
            ChatResponse response = model.chat(List.of(
                    Message.system(systemPrompt),
                    Message.user(userPrompt)), List.of());
            content = response.firstMessage().content();
        } catch (RuntimeException e) {
            return WorkerResult.failed("模型调用失败: " + messageOf(e));
        }
        try {
            JsonNode root = JsonOutput.parseObject(mapper, content);
            return toResult(root);
        } catch (RuntimeException e) {
            return WorkerResult.failed("模型输出无法解析: " + messageOf(e));
        }
    }

    private String buildSystemPrompt() {
        StringBuilder sb = new StringBuilder();
        sb.append("你是「").append(card.name()).append("」（id=").append(card.id()).append("）。\n")
                .append("角色说明：").append(card.description()).append('\n')
                .append("技能：").append(card.skills().isEmpty()
                        ? "（无）" : String.join("、", card.skills())).append('\n')
                .append("角色要求：").append(roleSystemPrompt).append('\n')
                .append("你只能看到发给你的消息，不要假设其他 Agent 的私有上下文。\n")
                .append("只输出 JSON，不要 Markdown，不要解释。格式：\n")
                .append("完成：{\"status\":\"done\",\"answer\":\"...\"}\n")
                .append("转交：{\"status\":\"handoff\",\"target\":\"目标 Agent id\",\"instruction\":\"给目标 Agent 的完整、自包含说明\"}\n")
                .append("失败：{\"status\":\"failed\",\"error\":\"...\"}\n");
        if (handoffTargets.isEmpty()) {
            sb.append("你不允许转交，只能完成或报告失败。\n");
        } else {
            sb.append("允许转交的目标：").append(String.join("、", handoffTargets))
                    .append("。只有确实需要其他专长时才转交。\n");
        }
        return sb.toString();
    }

    private WorkerResult toResult(JsonNode root) {
        String status = root.path("status").asText("").trim();
        switch (status) {
            case "done" -> {
                return WorkerResult.done(requireText(root, "answer"));
            }
            case "handoff" -> {
                String target = requireText(root, "target");
                String instruction = requireText(root, "instruction");
                if (!handoffTargets.contains(target)) {
                    return WorkerResult.failed("模型选择了未允许的转交目标: " + target);
                }
                return WorkerResult.handoff(target, instruction);
            }
            case "failed" -> {
                return WorkerResult.failed(requireText(root, "error"));
            }
            default -> {
                return WorkerResult.failed("模型输出 status 非法: "
                        + (status.isEmpty() ? "（空）" : status));
            }
        }
    }

    private static String requireText(JsonNode root, String field) {
        JsonNode node = root.path(field);
        if (!node.isTextual() || node.asText().isBlank()) {
            throw new IllegalArgumentException("缺少字段: " + field);
        }
        return node.asText().trim();
    }

    private static String messageOf(RuntimeException e) {
        String message = e.getMessage();
        return (message == null || message.isBlank()) ? e.getClass().getSimpleName() : message;
    }
}
