package com.example.agent.a12;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Stream;

/**
 * 工作区搜索：glob 路径匹配与 grep 文本匹配。
 * 默认跳过 .git/target/build/node_modules 等目录，不跟随符号链接，限制文件大小与结果条数，
 * 避免把整个仓库或二进制文件塞进模型上下文。
 */
public final class WorkspaceSearch {

    private static final Set<String> IGNORED_DIRS =
            Set.of(".git", "target", "build", "node_modules", ".idea", ".gradle");
    private static final long MAX_FILE_BYTES = 256 * 1024;
    private static final int MAX_LINE_CHARS = 300;
    private static final int MAX_RESULTS_CAP = 500;

    private final WorkspaceSandbox sandbox;

    public WorkspaceSearch(WorkspaceSandbox sandbox) {
        this.sandbox = Objects.requireNonNull(sandbox, "sandbox");
    }

    public List<String> glob(String pattern, int maxResults) {
        if (pattern == null || pattern.isBlank()) {
            throw new IllegalArgumentException("glob 模式不能为空");
        }
        validateMaxResults(maxResults);
        PathMatcher matcher;
        try {
            matcher = FileSystems.getDefault().getPathMatcher("glob:" + pattern);
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException("非法 glob 模式: " + pattern, e);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("非法 glob 模式: " + pattern, e);
        }
        Path root = sandbox.root();
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(path -> !path.equals(root))
                    .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .filter(path -> !ignored(root.relativize(path)))
                    .filter(path -> matcher.matches(root.relativize(path)))
                    .map(sandbox::relative)
                    .sorted()
                    .limit(maxResults)
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("glob 搜索失败", e);
        }
    }

    public List<String> grep(String regex, String path, int maxResults) {
        if (regex == null || regex.isEmpty()) {
            throw new IllegalArgumentException("grep 正则不能为空");
        }
        validateMaxResults(maxResults);
        Pattern pattern;
        try {
            pattern = Pattern.compile(regex);
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException("非法正则表达式: " + regex, e);
        }
        Path start = sandbox.resolveExisting(path == null || path.isBlank() ? "." : path);
        List<Path> files;
        if (Files.isRegularFile(start, LinkOption.NOFOLLOW_LINKS)) {
            files = List.of(start);
        } else {
            Path root = sandbox.root();
            try (Stream<Path> walk = Files.walk(start)) {
                files = walk.filter(path2 -> Files.isRegularFile(path2, LinkOption.NOFOLLOW_LINKS))
                        .filter(path2 -> !ignored(root.relativize(path2)))
                        .sorted()
                        .toList();
            } catch (IOException e) {
                throw new UncheckedIOException("grep 搜索失败", e);
            }
        }

        List<String> matches = new ArrayList<>();
        for (Path file : files) {
            if (matches.size() >= maxResults) {
                break;
            }
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            try {
                if (Files.size(file) > MAX_FILE_BYTES) {
                    continue;
                }
                byte[] bytes = Files.readAllBytes(file);
                if (containsNul(bytes)) {
                    continue;
                }
                String text = new String(bytes, StandardCharsets.UTF_8);
                String[] lines = text.split("\\R", -1);
                for (int i = 0; i < lines.length && matches.size() < maxResults; i++) {
                    Matcher matcher = pattern.matcher(lines[i]);
                    if (matcher.find()) {
                        String display = lines[i];
                        if (display.length() > MAX_LINE_CHARS) {
                            display = display.substring(0, MAX_LINE_CHARS) + "...";
                        }
                        matches.add(sandbox.relative(file) + ":" + (i + 1) + ": " + display.strip());
                    }
                }
            } catch (IOException e) {
                // 单个不可读文件不阻塞整个搜索，忽略即可；目录权限等由上层工作区保证
            }
        }
        return List.copyOf(matches);
    }

    private static void validateMaxResults(int maxResults) {
        if (maxResults < 1 || maxResults > MAX_RESULTS_CAP) {
            throw new IllegalArgumentException("maxResults 必须在 1.." + MAX_RESULTS_CAP + " 之间");
        }
    }

    private static boolean ignored(Path relative) {
        for (Path part : relative) {
            if (IGNORED_DIRS.contains(part.toString())) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsNul(byte[] bytes) {
        for (byte b : bytes) {
            if (b == 0) {
                return true;
            }
        }
        return false;
    }
}
