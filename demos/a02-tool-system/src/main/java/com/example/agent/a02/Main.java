package com.example.agent.a02;

import com.example.agent.core.agent.Agent;
import com.example.agent.core.agent.AgentResult;
import com.example.agent.core.llm.OpenAiCompatibleClient;
import com.example.agent.core.tool.AnnotatedTool;
import com.example.agent.core.tool.AnnotatedToolFactory;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;

/**
 * A2 最小可运行入口：注解声明工具 + 参数校验 + 只读/写分级。
 *
 * <p>运行前设置环境变量 {@code LLM_API_KEY}；可选 {@code LLM_BASE_URL}、{@code LLM_MODEL}。</p>
 */
public class Main {

    public static void main(String[] args) {
        String apiKey = System.getenv("LLM_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("缺少环境变量 LLM_API_KEY，示例不会发起真实调用。");
            System.err.println("用法（在仓库根目录执行）：");
            System.err.println("  LLM_API_KEY=sk-xxx mvn -q -DskipTests -pl a02-tool-system -am package exec:java");
            System.exit(1);
        }
        String baseUrl = envOrDefault("LLM_BASE_URL", "https://api.deepseek.com");
        String model = envOrDefault("LLM_MODEL", "deepseek-chat");

        List<AnnotatedTool> tools = AnnotatedToolFactory.from(new OrderTools());
        ToolRegistry registry = new ToolRegistry(new ObjectMapper());
        tools.forEach(registry::register);

        Agent agent = new Agent(
                new OpenAiCompatibleClient(baseUrl, apiKey, model),
                registry,
                "你是订单助手。查询订单、计算退款可以直接调用工具；"
                        + "取消订单是写操作，必须先得到用户明确确认，不能自行调用。",
                10);

        String question = args.length > 0
                ? String.join(" ", args)
                : "查询订单 A1001 的状态，并计算因 DAMAGED 可退款多少。";
        AgentResult result = agent.run(question);
        if (result.stoppedByLimit()) {
            System.err.println("已达到最大步数，Agent 停止。");
        }
        System.out.println("工具数：" + registry.definitions().size());
        System.out.println("问题：" + question);
        System.out.println("回答：" + result.answer());
        System.out.println("步数：" + result.steps());
    }

    private static String envOrDefault(String key, String fallback) {
        String value = System.getenv(key);
        return (value == null || value.isBlank()) ? fallback : value;
    }
}
