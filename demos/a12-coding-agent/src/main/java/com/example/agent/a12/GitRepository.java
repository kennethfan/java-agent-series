package com.example.agent.a12;

import com.example.agent.core.security.CommandResult;
import com.example.agent.core.security.SafeCommandRunner;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 受限 Git 操作：通过 SafeCommandRunner 调用固定参数的 git 子命令（无 shell、清空环境、限时）。
 * 不向模型暴露任意 git 子命令，避免 --exec-path/别名/hook 等被滥用；写操作由上层审批。
 */
public final class GitRepository {

    private final WorkspaceSandbox sandbox;
    private final String gitExecutable;
    private final SafeCommandRunner runner;

    public GitRepository(WorkspaceSandbox sandbox, Path gitExecutable,
                         Duration timeout, int maxOutputChars) {
        this.sandbox = Objects.requireNonNull(sandbox, "sandbox");
        Path executable = Objects.requireNonNull(gitExecutable, "gitExecutable")
                .toAbsolutePath().normalize();
        if (!Files.isExecutable(executable)) {
            throw new IllegalArgumentException("git 不可执行: " + executable);
        }
        this.gitExecutable = executable.toString();
        this.runner = new SafeCommandRunner(sandbox.root(), Set.of(this.gitExecutable),
                timeout, maxOutputChars);
    }

    /** 在本机常见位置探测 git；也可用环境变量 GIT_EXECUTABLE 覆盖（Main 中处理）。 */
    public static Path detectGitExecutable() {
        for (String candidate : List.of("/usr/bin/git", "/usr/local/bin/git", "/opt/homebrew/bin/git")) {
            Path path = Path.of(candidate);
            if (Files.isExecutable(path)) {
                return path;
            }
        }
        throw new IllegalStateException("未找到 git 可执行文件；请安装 git 或通过 GIT_EXECUTABLE 指定");
    }

    public String gitExecutable() {
        return gitExecutable;
    }

    public void init() {
        runChecked("init", "-q");
    }

    public boolean isRepository() {
        CommandResult result = runRaw("rev-parse", "--is-inside-work-tree");
        return result.exitCode() == 0 && result.output().trim().equals("true");
    }

    public String status() {
        String output = normalize(runChecked("status", "--short"));
        return output.isBlank() ? "(工作区干净)" : output;
    }

    public String diff() {
        String output = normalize(runChecked("diff", "--no-color"));
        return output.isBlank() ? "(没有未暂存改动)" : output;
    }

    public String log(int maxCount) {
        if (maxCount < 1 || maxCount > 50) {
            throw new IllegalArgumentException("maxCount 必须在 1..50 之间");
        }
        String output = normalize(runChecked("log", "--oneline", "-n", String.valueOf(maxCount)));
        return output.isBlank() ? "(没有提交)" : output;
    }

    public String commitAll(String message) {
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("commit message 不能为空");
        }
        if (message.length() > 2000) {
            throw new IllegalArgumentException("commit message 过长（最多 2000 字符）");
        }
        runChecked("add", "-A");
        String output = runChecked(
                "-c", "user.name=Coding Agent",
                "-c", "user.email=agent@example.invalid",
                "-c", "commit.gpgsign=false",
                "commit", "-m", message);
        return normalize(output);
    }

    private CommandResult runRaw(String... gitArgs) {
        List<String> command = new ArrayList<>();
        command.add(gitExecutable);
        command.add("--no-pager");
        command.addAll(List.of(gitArgs));
        return runner.run(command);
    }

    private String runChecked(String... gitArgs) {
        CommandResult result = runRaw(gitArgs);
        if (result.exitCode() != 0) {
            String output = normalize(result.output());
            if (output.length() > 1000) {
                output = output.substring(0, 1000) + "...";
            }
            throw new IllegalStateException("git 命令失败（exit=" + result.exitCode() + "）: " + output);
        }
        return result.output();
    }

    private static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String normalized = text.replace("\r\n", "\n");
        return normalized.endsWith("\n") ? normalized.substring(0, normalized.length() - 1) : normalized;
    }
}
