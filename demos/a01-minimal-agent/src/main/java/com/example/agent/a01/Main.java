package com.example.agent.a01;

import com.example.agent.core.agent.Agent;
import com.example.agent.core.agent.AgentResult;
import com.example.agent.core.llm.OpenAiCompatibleClient;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * A1 最小可运行入口。
 *
 * <p>运行前设置环境变量：</p>
 * <pre>
 *   LLM_API_KEY=sk-xxx                       （必填）
 *   LLM_BASE_URL=https://api.deepseek.com    （可选，默认 DeepSeek）
 *   LLM_MODEL=deepseek-chat                  （可选）
 * </pre>
 */
public class Main {

    public static void main(String[] args) {
        String apiKey = System.getenv("LLM_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("缺少环境变量 LLM_API_KEY，示例不会发起真实调用。");
            System.err.println("用法（在 demos/ 目录下执行）：");
            System.err.println("  LLM_API_KEY=sk-xxx mvn -q -DskipTests -pl a01-minimal-agent -am package exec:java");
            System.exit(1);
        }
        String baseUrl = envOrDefault("LLM_BASE_URL", "https://api.deepseek.com");
        String model = envOrDefault("LLM_MODEL", "deepseek-chat");

        ToolRegistry tools = new ToolRegistry(new ObjectMapper())
                .register(new AddTool())
                .register(new TimeTool());

        Agent agent = new Agent(
                new OpenAiCompatibleClient(baseUrl, apiKey, model),
                tools,
                "你是一个简洁的助手。需要计算或实时信息时，先调用工具，再根据工具结果回答；"
                        + "拿到结果后不要重复调用同一个工具。",
                10);

        String question = args.length > 0
                ? String.join(" ", args)
                : "现在是几点？另外帮我算一下 17 + 25。";

        AgentResult result = agent.run(question);
        if (result.stoppedByLimit()) {
            System.err.println("已达到最大步数，Agent 停止。");
        }
        System.out.println("问题：" + question);
        System.out.println("回答：" + result.answer());
        System.out.println("步数：" + result.steps());
    }

    private static String envOrDefault(String key, String fallback) {
        String value = System.getenv(key);
        return (value == null || value.isBlank()) ? fallback : value;
    }
}
