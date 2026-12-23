package com.example.agent.a12;

import com.example.agent.core.context.TokenEstimator;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 代码库上下文地图：只列工作区文件路径，按 token 预算截断；详细内容让模型按需 read_file/grep。
 * 避免把整个仓库直接灌进系统提示，体现 A3 的“预算内最小必要上下文”思想。
 */
public final class RepoMap {

    private static final Set<String> IGNORED_DIRS =
            Set.of(".git", "target", "build", "node_modules", ".idea", ".gradle");
    private static final int MAX_FILES = 500;
    private static final int MIN_TOKEN_BUDGET = 64;

    private RepoMap() {
    }

    public static String render(WorkspaceSandbox sandbox, TokenEstimator estimator,
                                int tokenBudget) {
        Objects.requireNonNull(sandbox, "sandbox");
        Objects.requireNonNull(estimator, "estimator");
        if (tokenBudget < MIN_TOKEN_BUDGET) {
            throw new IllegalArgumentException("tokenBudget 至少为 " + MIN_TOKEN_BUDGET);
        }
        List<String> files = listFiles(sandbox, MAX_FILES);
        String header = "工作区文件清单（仅路径，按需 read_file/grep 查看内容）：\n";
        if (estimator.estimate(header) > tokenBudget) {
            throw new IllegalArgumentException("tokenBudget 不足以容纳仓库地图标题");
        }
        List<String> included = new java.util.ArrayList<>();
        boolean truncated = false;
        for (String file : files) {
            String line = "- " + file + "\n";
            StringBuilder candidate = new StringBuilder(header);
            included.forEach(candidate::append);
            candidate.append(line);
            if (estimator.estimate(candidate.toString()) > tokenBudget) {
                truncated = true;
                break;
            }
            included.add(line);
        }
        while (truncated && included.size() < files.size()) {
            String note = "- ...（其余 " + (files.size() - included.size())
                    + " 个文件未列出，请用 glob 查找）\n";
            StringBuilder candidate = new StringBuilder(header);
            included.forEach(candidate::append);
            candidate.append(note);
            if (estimator.estimate(candidate.toString()) <= tokenBudget) {
                return candidate.toString();
            }
            if (included.isEmpty()) {
                break;
            }
            included.remove(included.size() - 1);
        }
        StringBuilder out = new StringBuilder(header);
        included.forEach(out::append);
        return out.toString();
    }

    public static List<String> listFiles(WorkspaceSandbox sandbox, int maxFiles) {
        Objects.requireNonNull(sandbox, "sandbox");
        if (maxFiles < 1) {
            throw new IllegalArgumentException("maxFiles 必须 >= 1");
        }
        Path root = sandbox.root();
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(path -> !path.equals(root))
                    .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .filter(path -> !ignored(root.relativize(path)))
                    .map(sandbox::relative)
                    .sorted()
                    .limit(maxFiles)
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("生成仓库地图失败", e);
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
}
