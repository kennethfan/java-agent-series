package com.example.agent.core.multi;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Objects;

/**
 * 用模型做 Supervisor 路由：输入目标、Agent 卡片和已有轨迹，输出 JSON 决策。
 */
public final class LlmSupervisorRouter implements SupervisorRouter {

    private final ChatModel model;
    private final ObjectMapper mapper;

    public LlmSupervisorRouter(ChatModel model) {
        this(model, new ObjectMapper());
    }

    public LlmSupervisorRouter(ChatModel model, ObjectMapper mapper) {
        this.model = Objects.requireNonNull(model, "model");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    @Override
    public RoutingDecision decide(String goal, List<AgentCard> cards, List<TraceEvent> trace) {
        StringBuilder cardsText = new StringBuilder();
        if (cards == null || cards.isEmpty()) {
            cardsText.append("（无）\n");
        } else {
            for (AgentCard card : cards) {
                cardsText.append("- id=").append(card.id())
                        .append(" | 名称=").append(card.name())
                        .append(" | 说明=").append(card.description())
                        .append(" | 技能=").append(String.join("、", card.skills()))
                        .append('\n');
            }
        }
        StringBuilder traceText = new StringBuilder();
        if (trace == null || trace.isEmpty()) {
            traceText.append("（无）");
        } else {
            for (TraceEvent event : trace) {
                traceText.append(event.seq()).append(". ")
                        .append(event.kind()).append(" | ")
                        .append(event.from()).append(" -> ").append(event.to())
                        .append(" | ").append(event.detail()).append('\n');
            }
        }

        String systemPrompt = "你是多 Agent 团队的主管（supervisor）。根据目标、可用 Agent 卡片和已有事件记录做下一步决策。\n"
                + "规则：只能委派给卡片中的 id；每次只委派 1 个 Agent；只有在已有结果足以回答目标时才 final；"
                + "不要编造未返回的信息；避免无意义地重复委派同一个 Agent。\n"
                + "只输出 JSON，不要 Markdown，不要解释。格式：\n"
                + "委派：{\"action\":\"delegate\",\"worker\":\"卡片 id\",\"instruction\":\"给该 Agent 的完整、自包含任务说明\"}\n"
                + "结束：{\"action\":\"final\",\"answer\":\"面向用户的最终回答\"}";
        String userPrompt = "目标：\n" + goal + "\n\n可用 Agent：\n" + cardsText
                + "\n已有事件：\n" + traceText;

        ChatResponse response = model.chat(List.of(
                Message.system(systemPrompt),
                Message.user(userPrompt)), List.of());
        String content = response.firstMessage().content();
        JsonNode root = JsonOutput.parseObject(mapper, content);
        String action = root.path("action").asText("").trim();
        if ("delegate".equals(action)) {
            return RoutingDecision.delegate(
                    requireText(root, "worker"), requireText(root, "instruction"));
        }
        if ("final".equals(action)) {
            return RoutingDecision.done(requireText(root, "answer"));
        }
        throw new IllegalArgumentException("主管输出 action 非法: " + action);
    }

    private static String requireText(JsonNode root, String field) {
        JsonNode node = root.path(field);
        if (!node.isTextual() || node.asText().isBlank()) {
            throw new IllegalArgumentException("主管输出缺少字段: " + field);
        }
        return node.asText().trim();
    }
}
