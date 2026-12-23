package com.example.agent.a07;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.OpenAiCompatibleClient;
import com.example.agent.core.multi.HandoffPolicy;
import com.example.agent.core.multi.LlmSupervisorRouter;
import com.example.agent.core.multi.SupervisorAgent;
import com.example.agent.core.multi.SupervisorResult;
import com.example.agent.core.multi.TraceEvent;
import com.example.agent.core.multi.WorkerAgent;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.UUID;

/**
 * A7 入口：Supervisor 根据卡片选择角色，退款初审员按规则交接给复核专员；
 * 每一步都记录在轨迹中，失败会沿轨迹明确返回。
 */
public class Main {

    public static void main(String[] args) {
        String apiKey = System.getenv("LLM_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("缺少环境变量 LLM_API_KEY，示例不会发起真实调用。");
            System.err.println("用法（在仓库根目录执行）：");
            System.err.println("  LLM_API_KEY=sk-xxx mvn -q -DskipTests -pl a07-multi-agent -am package exec:java");
            System.exit(1);
        }
        String baseUrl = envOrDefault("LLM_BASE_URL", "https://api.deepseek.com");
        String modelName = envOrDefault("LLM_MODEL", "deepseek-chat");
        ChatModel model = new OpenAiCompatibleClient(baseUrl, apiKey, modelName);
        ObjectMapper mapper = new ObjectMapper();

        Map<String, WorkerAgent> team = SupportTeam.build(model);
        HandoffPolicy handoffPolicy = HandoffPolicy.builder()
                .allow(SupportTeam.REFUND, SupportTeam.REFUND_SPECIALIST)
                .build();
        SupervisorAgent supervisor = new SupervisorAgent(
                new LlmSupervisorRouter(model, mapper), team, handoffPolicy, 8);

        String goal = args.length > 0
                ? String.join(" ", args)
                : "客户订单 ORD-1001：金额 880 元，支付后 3 天，已发货，客户已提供凭证。"
                + "客户申请退款，请先核对订单信息，再由退款专员复核并给出最终处理结论。";
        String taskId = "support-" + UUID.randomUUID().toString().substring(0, 8);

        SupervisorResult result;
        try {
            result = supervisor.run(taskId, goal);
        } catch (RuntimeException e) {
            System.out.println("运行异常：" + e.getMessage());
            System.exit(1);
            return;
        }

        System.out.println("任务ID：" + taskId);
        System.out.println("目标：" + goal);
        System.out.printf("状态：%s，Worker 调用 %d 次，交接 %d 次%n",
                result.status(), result.workerCalls(), result.handoffs());
        if (result.error() != null) {
            System.out.println("错误：" + result.error());
        }
        System.out.println("执行轨迹：");
        for (TraceEvent event : result.trace()) {
            System.out.printf("  %d. %-13s %s -> %s | %s%n",
                    event.seq(), event.kind(), event.from(), event.to(),
                    abbreviate(event.detail(), 180));
        }
        if (result.completed()) {
            System.out.println("最终回答：" + result.answer());
        } else {
            System.exit(1);
        }
    }

    private static String abbreviate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max) + "...";
    }

    private static String envOrDefault(String key, String fallback) {
        String value = System.getenv(key);
        return (value == null || value.isBlank()) ? fallback : value;
    }
}
