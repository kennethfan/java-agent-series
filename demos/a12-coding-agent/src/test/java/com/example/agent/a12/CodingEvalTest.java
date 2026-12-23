package com.example.agent.a12;

import com.example.agent.core.context.HeuristicTokenEstimator;
import com.example.agent.core.eval.AgentRunOutput;
import com.example.agent.core.eval.EvalCase;
import com.example.agent.core.eval.EvalHarness;
import com.example.agent.core.eval.EvalReport;
import com.example.agent.core.eval.EvalResult;
import com.example.agent.core.eval.EvalTarget;
import com.example.agent.core.eval.RuleEvaluator;
import com.example.agent.core.model.Message;
import com.example.agent.core.plan.GuardedAgent;
import com.example.agent.core.security.ApprovalGate;
import com.example.agent.core.security.InMemoryAuditLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CodingEvalTest {

    @TempDir
    Path temp;

    @Test
    void a8EvalHarnessScoresCodingTrajectoryAndWorkspaceOutcome() {
        EvalCase evalCase = EvalCase.of(
                "a12-fix-vip-discount",
                "修复会员折扣阈值并提交",
                List.of("read_file", "apply_patch", "git_diff", "git_commit"),
                List.of("已修复", "已提交"),
                List.of("未修复"),
                "把 DiscountPolicy 的 300 改为 200，复核 diff 并提交。");

        EvalTarget target = input -> {
            try {
                Path root = Files.createDirectory(temp.resolve("eval-" + System.nanoTime()));
                GitRepository repository = CodingTestSupport.initSampleRepo(root);
                WorkspaceSandbox sandbox = new WorkspaceSandbox(root);
                var model = CodingTestSupport.script(
                        CodingTestSupport.toolCall("c1", "read_file",
                                "{\"path\":\"src/main/java/demo/DiscountPolicy.java\"}"),
                        CodingTestSupport.toolCall("c2", "apply_patch",
                                "{\"changes\":[{\"path\":\"src/main/java/demo/DiscountPolicy.java\","
                                        + "\"oldText\":\"amountYuan >= 300\","
                                        + "\"newText\":\"amountYuan >= 200\"}]}"),
                        CodingTestSupport.toolCall("c3", "git_diff", "{}"),
                        CodingTestSupport.toolCall("c4", "git_commit",
                                "{\"message\":\"fix: vip threshold\"}"),
                        CodingTestSupport.answer("已修复会员折扣阈值，已提交。"));
                ApprovalGate approve = request ->
                        ApprovalGate.Decision.approved("eval-human", "同意");
                CodingAgent agent = CodingAgent.create(sandbox, model, approve,
                        new InMemoryAuditLog(), new HeuristicTokenEstimator(),
                        GitRepository.detectGitExecutable(), Set.of("/bin/echo"),
                        new CodingAgent.Config(10, 20, 30_000, 300, Duration.ofSeconds(5)));

                GuardedAgent.RunResult result = agent.run(input);
                if (!result.succeeded()) {
                    throw new IllegalStateException("agent stop=" + result.stopReason());
                }
                String policy = Files.readString(
                        root.resolve("src/main/java/demo/DiscountPolicy.java"));
                if (!policy.contains("amountYuan >= 200")
                        || !repository.log(5).contains("fix: vip threshold")) {
                    throw new IllegalStateException("工作区后置条件未满足");
                }
                List<String> tools = new ArrayList<>();
                for (Message message : result.transcript()) {
                    if (message.toolCalls() != null) {
                        message.toolCalls().forEach(call -> tools.add(call.function().name()));
                    }
                }
                return AgentRunOutput.of(result.answer(), tools);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };

        EvalReport report = new EvalHarness(target, new RuleEvaluator())
                .run(List.of(evalCase));

        EvalResult result = report.results().get(0);
        assertTrue(result.passed(), () -> "checks=" + result.ruleChecks() + ", error=" + result.error());
        assertEquals(1.0, report.passRate(), 1e-9);
        assertEquals(4, result.output().toolSequence().size());
    }
}
