package com.example.agent.a12;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/**
 * 工作区路径沙箱：所有文件工具只能访问 root 之内，拒绝绝对路径、.. 越界、.git 元数据，
 * 并通过 toRealPath 校验符号链接真实目标，防止通过软链接逃出工作区。
 * 这是应用层护栏，不替代容器/只读挂载/非 root 的 OS 级隔离。
 */
public final class WorkspaceSandbox {

    private final Path root;

    public WorkspaceSandbox(Path workspace) throws IOException {
        if (workspace == null) {
            throw new IllegalArgumentException("workspace 不能为 null");
        }
        Path absolute = workspace.toAbsolutePath().normalize();
        if (!Files.isDirectory(absolute)) {
            throw new IllegalArgumentException("工作区不存在或不是目录: " + absolute);
        }
        this.root = absolute.toRealPath();
    }

    public Path root() {
        return root;
    }

    /** 解析已存在的文件或目录；禁止 .git 元数据与越界/绝对路径。 */
    public Path resolveExisting(String path) {
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException("路径不能为空");
        }
        Path given = Path.of(path);
        if (given.isAbsolute()) {
            throw new SecurityException("不允许绝对路径: " + path);
        }
        Path candidate = root.resolve(given).normalize();
        if (!candidate.startsWith(root)) {
            throw new SecurityException("路径越出工作区: " + path);
        }
        if (isGitMetadata(root.relativize(candidate))) {
            throw new SecurityException("禁止访问 .git 元数据: " + path);
        }
        if (!Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("路径不存在: " + path);
        }
        Path real;
        try {
            real = candidate.toRealPath();
        } catch (IOException e) {
            throw new IllegalArgumentException("无法解析路径: " + path, e);
        }
        if (!real.startsWith(root)) {
            throw new SecurityException("路径通过符号链接越出工作区: " + path);
        }
        if (isGitMetadata(root.relativize(real))) {
            throw new SecurityException("禁止访问 .git 元数据: " + path);
        }
        return real;
    }

    /** 解析读取目标：必须是工作区内的普通文件。 */
    public Path resolveRead(String path) {
        Path target = resolveExisting(path);
        if (Files.isDirectory(target)) {
            throw new IllegalArgumentException("路径是目录，不能读取文件: " + path);
        }
        if (!Files.isRegularFile(target)) {
            throw new IllegalArgumentException("不是普通文件: " + path);
        }
        return target;
    }

    /**
     * 解析写入目标：允许创建缺失的父目录，但拒绝绝对路径、越界、.git、符号链接。
     * 返回真实路径（已存在的父目录）下的目标文件路径。
     */
    public Path resolveWrite(String path) {
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException("路径不能为空");
        }
        Path given = Path.of(path);
        if (given.isAbsolute()) {
            throw new SecurityException("不允许绝对路径: " + path);
        }
        Path candidate = root.resolve(given).normalize();
        if (!candidate.startsWith(root) || candidate.equals(root)) {
            throw new SecurityException("路径越出工作区: " + path);
        }
        Path relative = root.relativize(candidate);
        if (isGitMetadata(relative)) {
            throw new SecurityException("禁止写入 .git 元数据: " + path);
        }

        Path current = root;
        int nameCount = relative.getNameCount();
        for (int i = 0; i < nameCount - 1; i++) {
            Path next = current.resolve(relative.getName(i).toString());
            if (Files.exists(next, LinkOption.NOFOLLOW_LINKS)) {
                if (Files.isSymbolicLink(next) || !Files.isDirectory(next, LinkOption.NOFOLLOW_LINKS)) {
                    throw new SecurityException("父路径不是工作区内的安全目录: " + path);
                }
                Path real = toReal(next, path);
                if (!real.startsWith(root)) {
                    throw new SecurityException("父路径越出工作区: " + path);
                }
                current = real;
            } else {
                try {
                    Files.createDirectory(next);
                    current = next.toRealPath();
                } catch (IOException e) {
                    throw new UncheckedIOException("创建父目录失败: " + path, e);
                }
            }
        }

        Path target = current.resolve(relative.getFileName().toString());
        if (!target.startsWith(root)) {
            throw new SecurityException("路径越出工作区: " + path);
        }
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            if (Files.isSymbolicLink(target)) {
                throw new SecurityException("不允许写入符号链接: " + path);
            }
            Path real = toReal(target, path);
            if (!real.startsWith(root) || isGitMetadata(root.relativize(real))) {
                throw new SecurityException("目标路径越出工作区: " + path);
            }
            if (Files.isDirectory(real)) {
                throw new IllegalArgumentException("目标是目录: " + path);
            }
            return real;
        }
        return target;
    }

    /** 工作区相对路径，统一用 / 分隔，便于输出与跨平台展示。 */
    public String relative(Path path) {
        Path normalized = path.toAbsolutePath().normalize();
        if (!normalized.startsWith(root)) {
            throw new IllegalArgumentException("路径不在工作区: " + path);
        }
        return root.relativize(normalized).toString().replace('\\', '/');
    }

    private static Path toReal(Path path, String userPath) {
        try {
            return path.toRealPath();
        } catch (IOException e) {
            throw new IllegalArgumentException("无法解析路径: " + userPath, e);
        }
    }

    private static boolean isGitMetadata(Path relative) {
        for (Path part : relative) {
            if (".git".equals(part.toString())) {
                return true;
            }
        }
        return false;
    }
}
