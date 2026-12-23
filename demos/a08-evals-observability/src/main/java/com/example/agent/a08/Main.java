package com.example.agent.a08;

import com.example.agent.core.eval.EvalCase;
import com.example.agent.core.eval.EvalHarness;
import com.example.agent.core.eval.EvalReport;
import com.example.agent.core.eval.EvalResult;
import com.example.agent.core.eval.LlmAnswerJudge;
import com.example.agent.core.eval.RuleCheckResult;
import com.example.agent.core.eval.RuleEvaluator;
import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.OpenAiCompatibleClient;
import com.example.agent.core.obs.TraceMetrics;
import com.example.agent.core.obs.TraceSpan;
import com.example.agent.core.context.HeuristicTokenEstimator;

import java.util.List;

/**
 * A8 入口：运行评测集，打印通过率、延迟、Span/token 指标、失败规则与裁判结果，
 * 并可按 EVAL_MIN_PASS_RATE 做 CI 通过率阈值门禁。
 */
public class Main {

    public static void main(String[] args) {
        String apiKey = System.getenv("LLM_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("缺少环境变量 LLM_API_KEY，示例不会发起真实调用。");
            System.err.println("用法（在仓库根目录执行）：");
            System.err.println("  LLM_API_KEY=sk-xxx mvn -q -DskipTests -pl a08-evals-observability -am package exec:java");
            System.exit(1);
        }
        String baseUrl = envOrDefault("LLM_BASE_URL", "https://api.deepseek.com");
        String modelName = envOrDefault("LLM_MODEL", "deepseek-chat");
        ChatModel model = new OpenAiCompatibleClient(baseUrl, apiKey, modelName);

        SupportEvalTarget target = new SupportEvalTarget(model, "deepseek", modelName,
                new HeuristicTokenEstimator());
        EvalHarness harness = new EvalHarness(target, new RuleEvaluator(),
                new LlmAnswerJudge(model));

        List<EvalCase> cases = args.length == 0
                ? EvalCases.load()
                : List.of(new EvalCase("custom", String.join(" ", args),
                List.of(), List.of(), List.of(), ""));
        EvalReport report = harness.run(cases);

        System.out.println("评测用例：" + report.total()
                + "，通过：" + report.passedCount()
                + "，失败：" + report.failedCount()
                + String.format("，通过率：%.1f%%", report.passRate() * 100));
        System.out.printf("平均延迟：%.1f ms%n", report.averageLatencyMillis());

        double inputPrice = parseDouble(System.getenv("LLM_INPUT_USD_PER_MILLION"), 0.0);
        double outputPrice = parseDouble(System.getenv("LLM_OUTPUT_USD_PER_MILLION"), 0.0);
        boolean showCost = inputPrice > 0 || outputPrice > 0;

        for (EvalResult result : report.results()) {
            System.out.println("\n=== " + result.caseId() + " | "
                    + (result.passed() ? "PASS" : "FAIL") + " ===");
            if (result.error() != null) {
                System.out.println("错误：" + result.error());
            }
            if (result.output() != null) {
                System.out.println("工具轨迹：" + result.output().toolSequence());
            }
            TraceMetrics.Summary metrics = result.metrics();
            System.out.printf("指标：Span %d（模型 %d，工具 %d，错误 %d），tokens 输入 %d / 输出 %d（合计 %d），延迟 %d ms%n",
                    metrics.spanCount(), metrics.modelCalls(), metrics.toolCalls(),
                    metrics.errorCount(), metrics.inputTokens(), metrics.outputTokens(),
                    metrics.totalTokens(), result.latencyMillis());
            if (showCost) {
                System.out.printf("估算成本：$%.6f（输入 $%.2f/M，输出 $%.2f/M）%n",
                        metrics.estimatedCostUsd(inputPrice, outputPrice),
                        inputPrice, outputPrice);
            } else {
                System.out.println("估算成本：未配置单价（可设置 LLM_INPUT_USD_PER_MILLION / LLM_OUTPUT_USD_PER_MILLION）");
            }
            for (RuleCheckResult check : result.failedRules()) {
                System.out.println("规则失败 [" + check.name() + "] " + check.detail());
            }
            if (result.judgeVerdict() != null) {
                System.out.printf("裁判：passed=%s，score=%.2f，理由=%s%n",
                        result.judgeVerdict().passed(), result.judgeVerdict().score(),
                        result.judgeVerdict().reasoning());
            }
            if (result.output() != null) {
                System.out.println("回答：" + abbreviate(result.output().answer(), 200));
                System.out.println("Span：");
                for (TraceSpan span : result.output().spans()) {
                    System.out.printf("  %-10s %-5s %s%n", span.kind(), span.status(), span.name());
                }
            }
        }

        double threshold = parseDouble(System.getenv("EVAL_MIN_PASS_RATE"), 0.67);
        if (report.passRate() + 1e-9 < threshold) {
            System.out.printf("通过率 %.1f%% 低于阈值 %.1f%%（EVAL_MIN_PASS_RATE）%n",
                    report.passRate() * 100, threshold * 100);
            System.exit(1);
        }
    }

    private static String abbreviate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max) + "...";
    }

    private static double parseDouble(String value, double fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            System.err.println("忽略非法数字配置: " + value);
            return fallback;
        }
    }

    private static String envOrDefault(String key, String fallback) {
        String value = System.getenv(key);
        return (value == null || value.isBlank()) ? fallback : value;
    }
}
