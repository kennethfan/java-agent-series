package com.example.agent.a06;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.OpenAiCompatibleClient;
import com.example.agent.core.workflow.CheckpointStore;
import com.example.agent.core.workflow.JsonFileCheckpointStore;
import com.example.agent.core.workflow.WorkflowEngine;
import com.example.agent.core.workflow.WorkflowGraph;
import com.example.agent.core.workflow.WorkflowRun;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A6 入口：先用确定性路径展示规则自动通过/拒绝，再用 AI 摘要 + 人工审批展示暂停与恢复。
 * 未配置 LLM_API_KEY 时仍可运行确定性路径；AI 路径仅在提供 Key 时执行。
 */
public class Main {

    public static void main(String[] args) {
        String apiKey = System.getenv("LLM_API_KEY");
        boolean hasKey = apiKey != null && !apiKey.isBlank();
        ChatModel model = hasKey
                ? new OpenAiCompatibleClient(
                        envOrDefault("LLM_BASE_URL", "https://api.deepseek.com"),
                        apiKey,
                        envOrDefault("LLM_MODEL", "deepseek-chat"))
                : (messages, tools) -> {
                    throw new IllegalStateException("未配置 LLM_API_KEY，无法调用 AI 审核节点");
                };

        WorkflowGraph graph = RefundWorkflow.build(model);
        Path checkpointDir = Path.of("target", "workflow-checkpoints");
        CheckpointStore store = new JsonFileCheckpointStore(checkpointDir);
        WorkflowEngine engine = new WorkflowEngine(graph, store, 20);
        String prefix = "refund-" + UUID.randomUUID().toString().substring(0, 8);

        // 1) 128 元、支付后 2 天、未发货：规则自动通过，不调用模型
        Map<String, Object> lowInput = new LinkedHashMap<>();
        lowInput.put(RefundWorkflow.KEY_ORDER_ID, "ORD-LOW-001");
        lowInput.put(RefundWorkflow.KEY_AMOUNT_YUAN, 128);
        lowInput.put(RefundWorkflow.KEY_DAYS_SINCE_PAYMENT, 2);
        lowInput.put(RefundWorkflow.KEY_SHIPPED, false);
        lowInput.put(RefundWorkflow.KEY_EVIDENCE_PROVIDED, false);
        print("小额未发货（确定性路径）", engine.start(prefix + "-low", lowInput));

        // 2) 560 元、已发货、无凭证：规则拒绝，不调用模型
        Map<String, Object> rejectInput = new LinkedHashMap<>();
        rejectInput.put(RefundWorkflow.KEY_ORDER_ID, "ORD-REJ-001");
        rejectInput.put(RefundWorkflow.KEY_AMOUNT_YUAN, 560);
        rejectInput.put(RefundWorkflow.KEY_DAYS_SINCE_PAYMENT, 2);
        rejectInput.put(RefundWorkflow.KEY_SHIPPED, true);
        rejectInput.put(RefundWorkflow.KEY_EVIDENCE_PROVIDED, false);
        print("已发货无凭证（确定性拒绝）", engine.start(prefix + "-reject", rejectInput));

        if (!hasKey) {
            System.out.println("\n未配置 LLM_API_KEY：确定性路径已运行；跳过 AI 摘要 + 人工审批示例。");
            System.out.println("启用完整示例：LLM_API_KEY=sk-xxx mvn -q -DskipTests -pl a06-workflow -am package exec:java");
            return;
        }

        // 3) 880 元、已发货、有凭证：AI 摘要 → 人工审批暂停 → 模拟人工批准 → 退款完成
        Map<String, Object> highInput = new LinkedHashMap<>();
        highInput.put(RefundWorkflow.KEY_ORDER_ID, "ORD-HIGH-001");
        highInput.put(RefundWorkflow.KEY_AMOUNT_YUAN, 880);
        highInput.put(RefundWorkflow.KEY_DAYS_SINCE_PAYMENT, 3);
        highInput.put(RefundWorkflow.KEY_SHIPPED, true);
        highInput.put(RefundWorkflow.KEY_EVIDENCE_PROVIDED, true);
        String highRunId = prefix + "-high";
        WorkflowRun waiting = engine.start(highRunId, highInput);
        print("高金额已发货（等待人工审批）", waiting);
        if (!waiting.waitingInput()) {
            System.out.println("未进入等待审批状态，停止。error=" + waiting.error());
            return;
        }
        System.out.println("待人工输入 prompt：" + waiting.prompt());
        System.out.println("断点目录：" + checkpointDir.toAbsolutePath());

        // 演示中直接模拟外部审批系统提交的输入；生产中由接口/页面收到审批后再调用 resume
        WorkflowRun completed = engine.resume(highRunId, Map.of("approved", true, "comment", "同意退款"));
        print("人工审批通过后", completed);
    }

    private static void print(String title, WorkflowRun run) {
        System.out.println("\n=== " + title + " ===");
        System.out.println("runId=" + run.runId() + " status=" + run.status() + " steps=" + run.steps());
        System.out.println("state=" + run.state());
        if (run.prompt() != null) {
            System.out.println("prompt=" + run.prompt());
        }
        if (run.error() != null) {
            System.out.println("error=" + run.error());
        }
    }

    private static String envOrDefault(String key, String fallback) {
        String value = System.getenv(key);
        return (value == null || value.isBlank()) ? fallback : value;
    }
}
