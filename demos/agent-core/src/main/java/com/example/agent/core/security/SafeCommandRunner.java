package com.example.agent.core.security;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 进程级受限命令执行器：
 * - 仅允许执行绝对路径白名单中的可执行文件；
 * - 不经过 shell（无 sh -c / cmd /c），参数以列表逐个传递，分号/管道等只是普通字符；
 * - 清空继承的环境变量并设置最小环境；固定工作目录为受限 workspace；
 * - 超时强制终止进程，输出超过上限只保留前 N 字符。
 *
 * 这不是完整沙箱：生产还需容器/微虚拟机/只读文件系统/无网络/非 root/资源 limit 等多层隔离。
 */
public final class SafeCommandRunner {

    private static final int MAX_ARGS = 64;
    private static final int MAX_ARG_LENGTH = 4096;

    private final Path workspace;
    private final Set<String> allowedCommands;
    private final Duration timeout;
    private final int maxOutputChars;

    public SafeCommandRunner(Path workspace, Set<String> allowedCommands,
                             Duration timeout, int maxOutputChars) {
        this.workspace = Objects.requireNonNull(workspace, "workspace")
                .toAbsolutePath().normalize();
        if (allowedCommands == null || allowedCommands.isEmpty()) {
            throw new IllegalArgumentException("allowedCommands 不能为空");
        }
        Set<String> copy = new LinkedHashSet<>();
        for (String command : allowedCommands) {
            if (command == null || command.isBlank() || !Path.of(command).isAbsolute()) {
                throw new IllegalArgumentException("白名单命令必须是绝对路径: " + command);
            }
            copy.add(command);
        }
        this.allowedCommands = Collections.unmodifiableSet(copy);
        this.timeout = Objects.requireNonNull(timeout, "timeout");
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout 必须大于 0");
        }
        if (maxOutputChars < 1) {
            throw new IllegalArgumentException("maxOutputChars 必须 >= 1");
        }
        this.maxOutputChars = maxOutputChars;
    }

    public CommandResult run(List<String> command) {
        validateCommand(command);
        String executable = command.get(0);
        Path directory;
        try {
            directory = workspace.toRealPath();
        } catch (IOException e) {
            throw new CommandExecutionException("工作目录不可用: " + e.getMessage(), e);
        }
        if (!Files.isDirectory(directory)) {
            throw new CommandExecutionException("工作目录不是目录: " + directory);
        }

        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(directory.toFile());
        builder.redirectErrorStream(true);
        builder.environment().clear();
        builder.environment().put("PATH", "/usr/bin:/bin:/usr/sbin:/sbin");
        builder.environment().put("LANG", "C.UTF-8");

        Process process;
        try {
            process = builder.start();
        } catch (IOException e) {
            throw new CommandExecutionException("启动命令失败: " + e.getMessage(), e);
        }
        try {
            process.getOutputStream().close();
        } catch (IOException ignored) {
            // 标准输入关闭失败不影响后续超时/输出读取控制
        }

        CompletableFuture<ReadResult> outputFuture = CompletableFuture.supplyAsync(() -> {
            try {
                return readLimited(process.getInputStream(), maxOutputChars);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });

        boolean finished;
        try {
            finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new CommandExecutionException("等待命令被中断", e);
        }
        if (!finished) {
            process.destroyForcibly();
            try {
                process.getInputStream().close();
            } catch (IOException ignored) {
                // 已强制终止，关闭流失败不覆盖超时错误
            }
            try {
                process.waitFor(2, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            throw new CommandExecutionException("命令执行超时（" + timeout.toMillis() + " ms）");
        }

        ReadResult read;
        try {
            read = outputFuture.get(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CommandExecutionException("读取命令输出被中断", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new CommandExecutionException("读取命令输出失败: " + e.getMessage(), e);
        }
        return new CommandResult(process.exitValue(), read.output(), read.truncated());
    }

    private void validateCommand(List<String> command) {
        if (command == null || command.isEmpty()) {
            throw new IllegalArgumentException("命令不能为空");
        }
        if (command.size() > MAX_ARGS) {
            throw new IllegalArgumentException("参数过多，最多 " + MAX_ARGS + " 个");
        }
        String executable = command.get(0);
        if (executable == null || executable.isBlank()
                || !Path.of(executable).isAbsolute()
                || !allowedCommands.contains(executable)) {
            throw new SecurityException("命令不在白名单（必须为允许的绝对路径）: " + executable);
        }
        for (String arg : command) {
            if (arg == null || arg.indexOf('\0') >= 0 || arg.length() > MAX_ARG_LENGTH) {
                throw new IllegalArgumentException("非法命令参数");
            }
        }
    }

    private static ReadResult readLimited(InputStream input, int maxChars) throws IOException {
        StringBuilder output = new StringBuilder();
        boolean truncated = false;
        char[] buffer = new char[2048];
        try (Reader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8))) {
            int read;
            while ((read = reader.read(buffer)) != -1) {
                int remaining = maxChars - output.length();
                if (remaining > 0) {
                    int take = Math.min(read, remaining);
                    output.append(buffer, 0, take);
                    if (take < read) {
                        truncated = true;
                    }
                } else {
                    truncated = true;
                }
            }
        }
        return new ReadResult(output.toString(), truncated);
    }

    private record ReadResult(String output, boolean truncated) {
    }
}
