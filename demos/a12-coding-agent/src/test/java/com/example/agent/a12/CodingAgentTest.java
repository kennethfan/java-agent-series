package com.example.agent.a12;

import com.example.agent.core.context.HeuristicTokenEstimator;
import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.Message;
import com.example.agent.core.plan.GuardedAgent;
import com.example.agent.core.security.ApprovalGate;
import com.example.agent.core.security.AuditEvent;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CodingAgentTest {

    @TempDir
    Path temp;

    @Test
    void scriptedAgentReadsSearchesPatchesRunsApprovedCommandAndCommits() throws Exception {
        Path root = Files.createDirectory(temp.resolve("repo"));
        GitRepository repository = CodingTestSupport.initSampleRepo(root);
        WorkspaceSandbox sandbox = new WorkspaceSandbox(root);
        InMemoryAuditLog audit = new InMemoryAuditLog();
        List<ApprovalGate.Request> approvalRequests = new ArrayList<>();
        ApprovalGate gate = request -> {
            approvalRequests.add(request);
            return ApprovalGate.Decision.approved("test-human", "同意");
        };
        ChatModel model = CodingTestSupport.script(
                CodingTestSupport.toolCall("c1", "read_file",
                        "{\"path\":\"src/main/java/demo/DiscountPolicy.java\"}"),
                CodingTestSupport.toolCall("c2", "grep",
                        "{\"pattern\":\"amountYuan\",\"path\":\"src\"}"),
                CodingTestSupport.toolCall("c3", "apply_patch",
                        "{\"changes\":[{\"path\":\"src/main/java/demo/DiscountPolicy.java\","
                                + "\"oldText\":\"amountYuan >= 300\","
                                + "\"newText\":\"amountYuan >= 200\"}]}"),
                CodingTestSupport.toolCall("c4", "git_diff", "{}"),
                CodingTestSupport.toolCall("c5", "run_command",
                        "{\"command\":[\"/bin/echo\",\"tests-passed\"]}"),
                CodingTestSupport.toolCall("c6", "git_commit",
                        "{\"message\":\"fix: vip discount threshold\"}"),
                CodingTestSupport.answer("已修复会员折扣阈值（满 200 减 30），已复核并提交。"));

        CodingAgent agent = CodingAgent.create(sandbox, model, gate, audit,
                new HeuristicTokenEstimator(), GitRepository.detectGitExecutable(),
                Set.of("/bin/echo"),
                new CodingAgent.Config(12, 20, 40_000, 400, Duration.ofSeconds(5)));

        assertTrue(agent.systemPrompt().contains("DiscountPolicy.java"));
        assertTrue(agent.systemPrompt().contains("不可信数据"));

        GuardedAgent.RunResult result = agent.run("修复会员折扣阈值并提交");

        assertTrue(result.succeeded(), () -> "stop=" + result.stopReason());
        assertEquals(7, result.steps());
        String fixed = Files.readString(root.resolve("src/main/java/demo/DiscountPolicy.java"));
        assertTrue(fixed.contains("amountYuan >= 200"));
        assertFalse(fixed.contains("amountYuan >= 300"));
        assertTrue(repository.log(5).contains("fix: vip discount threshold"));

        List<Message> toolMessages = result.transcript().stream()
                .filter(message -> "tool".equals(message.role())).toList();
        assertEquals(6, toolMessages.size());
        assertTrue(toolMessages.get(0).content().contains("amountYuan >= 300"));
        assertTrue(toolMessages.get(1).content().contains("DiscountPolicy.java:"));
        assertTrue(toolMessages.get(2).content().contains("补丁已原子应用"));
        assertTrue(toolMessages.get(3).content().contains("amountYuan >= 200"));
        assertTrue(toolMessages.get(4).content().contains("exitCode=0"));
        assertTrue(toolMessages.get(4).content().contains("tests-passed"));
        assertTrue(toolMessages.get(5).content().contains("fix: vip discount threshold"));

        assertEquals(List.of("run_command", "git_commit"),
                approvalRequests.stream().map(ApprovalGate.Request::action).toList());
        assertEquals(6, audit.count(AuditEvent.Kind.TOOL_ALLOWED));
        assertEquals(2, audit.count(AuditEvent.Kind.APPROVAL_GRANTED));
        assertEquals(0, audit.count(AuditEvent.Kind.APPROVAL_DENIED));
    }

    @Test
    void deniedApprovalReturnsErrorAndLeavesWorkspaceUntouched() throws Exception {
        Path root = Files.createDirectory(temp.resolve("repo"));
        CodingTestSupport.initSampleRepo(root);
        WorkspaceSandbox sandbox = new WorkspaceSandbox(root);
        InMemoryAuditLog audit = new InMemoryAuditLog();
        List<ApprovalGate.Request> approvalRequests = new ArrayList<>();
        ApprovalGate deny = request -> {
            approvalRequests.add(request);
            return ApprovalGate.Decision.rejected("test-human", "不允许覆盖文件");
        };
        ChatModel model = CodingTestSupport.script(
                CodingTestSupport.toolCall("c1", "write_file",
                        "{\"path\":\"src/main/java/demo/DiscountPolicy.java\","
                                + "\"content\":\"SHOULD_NOT_BE_WRITTEN\"}"),
                CodingTestSupport.answer("审批被拒绝，未修改文件。"));
        String original = Files.readString(
                root.resolve("src/main/java/demo/DiscountPolicy.java"));

        CodingAgent agent = CodingAgent.create(sandbox, model, deny, audit,
                new HeuristicTokenEstimator(), GitRepository.detectGitExecutable(),
                Set.of("/bin/echo"));

        GuardedAgent.RunResult result = agent.run("覆盖文件");

        assertTrue(result.succeeded());
        assertEquals(2, result.steps());
        assertEquals(original, Files.readString(
                root.resolve("src/main/java/demo/DiscountPolicy.java")));
        List<Message> toolMessages = result.transcript().stream()
                .filter(message -> "tool".equals(message.role())).toList();
        assertEquals(1, toolMessages.size());
        assertTrue(toolMessages.get(0).content().contains("审批未通过"));
        assertEquals(1, approvalRequests.size());
        assertEquals("write_file", approvalRequests.get(0).action());
        assertEquals(1, audit.count(AuditEvent.Kind.APPROVAL_DENIED));
        assertEquals(0, audit.count(AuditEvent.Kind.APPROVAL_GRANTED));
        assertEquals(1, audit.count(AuditEvent.Kind.TOOL_ALLOWED));
    }
}
