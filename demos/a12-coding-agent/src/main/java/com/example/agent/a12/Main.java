package com.example.agent.a12;

import com.example.agent.core.context.HeuristicTokenEstimator;
import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.OpenAiCompatibleClient;
import com.example.agent.core.model.Message;
import com.example.agent.core.reliability.RetryPolicy;
import com.example.agent.core.reliability.RetryingChatModel;
import com.example.agent.core.reliability.TimeLimitedChatModel;
import com.example.agent.core.security.ApprovalGate;
import com.example.agent.core.security.AuditEvent;
import com.example.agent.core.security.InMemoryAuditLog;
import com.example.agent.core.security.SecurityPrincipal;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Set;

/**
 * A12 入口：在**示例工作区**（不是本仓库源码）上运行真实 Coding Agent。
 * 需要 LLM_API_KEY；默认对 write_file/run_command/git_commit 拒绝审批，
 * 设置 CODING_AGENT_AUTO_APPROVE=true 才自动批准（仅演示）。
 */
public class Main {

    private static final String DEFAULT_TASK = """
            请先阅读 README.md 与 src/main/java/demo/DiscountPolicy.java，找出会员折扣阈值与文档不一致之处；\
            用 apply_patch 做最小修复，并用 git_diff 复核。若需要 run_command 或 git_commit 但审批被拒绝，\
            不要重试，直接说明未执行；最后总结修改文件、验证结果与未完成事项。""";

    public static void main(String[] args) throws Exception {
        String apiKey = System.getenv("LLM_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("缺少环境变量 LLM_API_KEY；A12 示例会操作示例工作区并调用真实模型。");
            System.err.println("在仓库根目录运行：");
            System.err.println("  LLM_API_KEY=sk-xxx mvn -q -DskipTests -pl a12-coding-agent -am package exec:java");
            System.err.println("可选：CODING_AGENT_AUTO_APPROVE=true（仅演示）、CODING_WORKSPACE=/path/to/repo、CODING_TASK=...");
            System.exit(1);
        }

        String workspaceEnv = System.getenv("CODING_WORKSPACE");
        Path workspacePath;
        if (workspaceEnv == null || workspaceEnv.isBlank()) {
            workspacePath = Path.of("target", "a12-demo-workspace");
            DemoWorkspace.seed(workspacePath);
        } else {
            workspacePath = Path.of(workspaceEnv);
            if (!Files.isDirectory(workspacePath)) {
                throw new IllegalArgumentException("CODING_WORKSPACE 不存在或不是目录: " + workspacePath);
            }
        }
        WorkspaceSandbox sandbox = new WorkspaceSandbox(workspacePath);

        String gitEnv = System.getenv("GIT_EXECUTABLE");
        Path gitPath = (gitEnv == null || gitEnv.isBlank())
                ? GitRepository.detectGitExecutable() : Path.of(gitEnv);
        GitRepository git = new GitRepository(sandbox, gitPath, Duration.ofSeconds(15), 16_000);
        if (!git.isRepository()) {
            git.init();
            git.commitAll("baseline: demo billing service");
            System.out.println("已初始化示例工作区 git 仓库：" + sandbox.root());
        }

        boolean autoApprove = "true".equalsIgnoreCase(System.getenv("CODING_AGENT_AUTO_APPROVE"));
        ApprovalGate gate = request -> {
            System.out.println("[审批请求] id=" + request.requestId()
                    + " action=" + request.action() + " summary=" + request.summary());
            if (autoApprove) {
                return ApprovalGate.Decision.approved("env-auto-approve",
                        "CODING_AGENT_AUTO_APPROVE=true（仅演示）");
            }
            return ApprovalGate.Decision.rejected("default-deny",
                    "默认拒绝；设置 CODING_AGENT_AUTO_APPROVE=true 才自动批准（仅演示）");
        };

        String baseUrl = envOrDefault("LLM_BASE_URL", "https://api.deepseek.com");
        String modelName = envOrDefault("LLM_MODEL", "deepseek-chat");
        ChatModel rawModel = new OpenAiCompatibleClient(baseUrl, apiKey, modelName);
        InMemoryAuditLog audit = new InMemoryAuditLog();
        String task = args.length > 0 ? String.join(" ", args)
                : envOrDefault("CODING_TASK", DEFAULT_TASK.strip());

        System.out.println("工作区：" + sandbox.root());
        System.out.println("模型：" + baseUrl + " / " + modelName);
        System.out.println("审批模式：" + (autoApprove ? "自动批准（仅演示）" : "默认拒绝（需显式审批）"));
        System.out.println("命令白名单：[/bin/echo]（演示；按需在代码中扩展并置于容器/隔离环境）");
        System.out.println("任务：" + task);

        try (TimeLimitedChatModel limited = new TimeLimitedChatModel(
                rawModel, Duration.ofSeconds(90))) {
            ChatModel resilient = new RetryingChatModel(limited,
                    new RetryPolicy(2, Duration.ofMillis(500), 2.0, Duration.ofSeconds(2)));
            CodingAgent agent = CodingAgent.create(sandbox, resilient, gate, audit,
                    new HeuristicTokenEstimator(), gitPath, Set.of("/bin/echo"),
                    new CodingAgent.Config(16, 30, 60_000, 600, Duration.ofSeconds(10)));
            var result = agent.run(task);

            System.out.println("\n=== 运行结果 ===");
            System.out.println("stopReason=" + result.stopReason() + ", steps=" + result.steps());
            for (Message message : result.transcript()) {
                if ("tool".equals(message.role())) {
                    System.out.println("[tool] " + abbreviate(message.content(), 240).replace("\n", "\\n"));
                }
            }
            System.out.println("回答：" + result.answer());
            System.out.println("审计事件：" + audit.events().size());
            for (AuditEvent event : audit.events()) {
                System.out.println("  " + event.kind() + " subject=" + event.subject()
                        + " action=" + event.action() + " allowed=" + event.allowed());
            }
            if (!result.succeeded()) {
                System.exit(1);
            }
        }
    }

    private static String envOrDefault(String key, String fallback) {
        String value = System.getenv(key);
        return (value == null || value.isBlank()) ? fallback : value;
    }

    private static String abbreviate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max) + "...";
    }
}
