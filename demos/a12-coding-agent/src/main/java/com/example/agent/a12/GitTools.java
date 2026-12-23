package com.example.agent.a12;

import com.example.agent.core.annotation.AgentTool;
import com.example.agent.core.annotation.AgentToolParam;
import com.example.agent.core.tool.SideEffect;

/**
 * Git 工具集合：只读状态/差异/日志由 CodingAgent 自动授权；git_commit 在 CodingAgent 中包审批门。
 */
public final class GitTools {

    private final GitRepository repository;

    public GitTools(GitRepository repository) {
        this.repository = repository;
    }

    @AgentTool(name = "git_status",
            description = "查看工作区 git 状态（porcelain 短格式，只读）。",
            sideEffect = SideEffect.READ_ONLY, idempotent = true)
    public String status() {
        return repository.status();
    }

    @AgentTool(name = "git_diff",
            description = "查看当前未暂存的 git diff（只读）。用于修改后复核补丁。",
            sideEffect = SideEffect.READ_ONLY, idempotent = true)
    public String diff() {
        return repository.diff();
    }

    @AgentTool(name = "git_log",
            description = "查看最近提交记录（只读）；maxCount 可选，默认 10，最大 50。",
            sideEffect = SideEffect.READ_ONLY, idempotent = true)
    public String log(
            @AgentToolParam(name = "maxCount", description = "最多返回的提交数，可选，默认 10，最大 50", required = false) Integer maxCount) {
        int count = maxCount == null ? 10 : maxCount;
        return repository.log(count);
    }

    @AgentTool(name = "git_commit",
            description = "暂存工作区全部改动并创建一次 git 提交（写操作，需要人工审批）。message 为提交说明。",
            sideEffect = SideEffect.WRITE, idempotent = false)
    public String commit(
            @AgentToolParam(name = "message", description = "提交说明（commit message）") String message) {
        return repository.commitAll(message);
    }
}
