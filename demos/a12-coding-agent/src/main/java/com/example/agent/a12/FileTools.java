package com.example.agent.a12;

import com.example.agent.core.annotation.AgentTool;
import com.example.agent.core.annotation.AgentToolParam;
import com.example.agent.core.tool.SideEffect;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 文件读写工具：read_file 只读分页；write_file 整文件覆盖（在 CodingAgent 中需要人工审批）。
 * 所有路径经 WorkspaceSandbox 限制在工作区内。
 */
public final class FileTools {

    private static final long MAX_READ_BYTES = 2_000_000L;
    private static final int DEFAULT_MAX_LINES = 200;
    private static final int MAX_LINES_CAP = 400;

    private final WorkspaceSandbox sandbox;

    public FileTools(WorkspaceSandbox sandbox) {
        this.sandbox = sandbox;
    }

    @AgentTool(name = "read_file",
            description = "读取工作区内文本文件并显示行号。path 为相对工作区路径；可用 startLine/maxLines 分页，默认从第 1 行起最多 200 行（上限 400）。",
            sideEffect = SideEffect.READ_ONLY, idempotent = true)
    public String readFile(
            @AgentToolParam(name = "path", description = "相对工作区路径，例如 src/main/java/demo/App.java") String path,
            @AgentToolParam(name = "startLine", description = "起始行，从 1 开始；可选，默认 1", required = false) Integer startLine,
            @AgentToolParam(name = "maxLines", description = "最多读取行数；可选，默认 200，最大 400", required = false) Integer maxLines) throws IOException {
        Path file = sandbox.resolveRead(path);
        int start = startLine == null ? 1 : startLine;
        int limit = maxLines == null ? DEFAULT_MAX_LINES : maxLines;
        if (start < 1) {
            throw new IllegalArgumentException("startLine 必须 >= 1");
        }
        if (limit < 1 || limit > MAX_LINES_CAP) {
            throw new IllegalArgumentException("maxLines 必须在 1.." + MAX_LINES_CAP + " 之间");
        }
        if (Files.size(file) > MAX_READ_BYTES) {
            throw new IllegalArgumentException("文件过大（超过 2MB），请用 grep 定位行号或分块读取");
        }
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        int total = lines.size();
        StringBuilder out = new StringBuilder();
        out.append("文件：").append(sandbox.relative(file))
                .append("（共 ").append(total).append(" 行）\n");
        if (total == 0) {
            return out.append("(空文件)").toString();
        }
        int from = Math.min(start, total);
        int to = Math.min(total, from - 1 + limit);
        out.append("显示第 ").append(from).append("-").append(to).append(" 行：\n");
        for (int i = from - 1; i < to; i++) {
            out.append(String.format("%4d | %s%n", i + 1, lines.get(i)));
        }
        if (to < total) {
            out.append("... 还有 ").append(total - to).append(" 行；可用 startLine=")
                    .append(to + 1).append(" 继续读取\n");
        }
        return out.toString();
    }

    @AgentTool(name = "write_file",
            description = "覆盖写入工作区内的文本文件（会创建父目录；整文件覆盖，高风险，需要人工审批）。小范围修改优先使用 apply_patch。",
            sideEffect = SideEffect.WRITE, idempotent = false)
    public String writeFile(
            @AgentToolParam(name = "path", description = "相对工作区路径") String path,
            @AgentToolParam(name = "content", description = "文件的完整新内容") String content) throws IOException {
        if (content == null) {
            throw new IllegalArgumentException("content 不能为 null");
        }
        Path target = sandbox.resolveWrite(path);
        Files.writeString(target, content, StandardCharsets.UTF_8);
        return "已写入 " + sandbox.relative(target) + "（" + content.length() + " 字符）";
    }
}
