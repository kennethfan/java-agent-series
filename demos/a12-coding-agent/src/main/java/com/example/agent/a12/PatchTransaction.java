package com.example.agent.a12;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 原子文本补丁事务：多处替换要么全部生效，要么回滚到应用前。
 * 每处修改要求 oldText 在文件中恰好出现一次；oldText 为空表示创建不存在的新文件。
 * 修改前记录快照，事务成功后可 rollback() 恢复；失败时自动回滚。
 * 这是最小精准补丁器（不是完整 unified diff 解析器）。
 */
public final class PatchTransaction {

    public record Edit(String path, String oldText, String newText) {

        public Edit {
            if (path == null || path.isBlank()) {
                throw new IllegalArgumentException("path 不能为空");
            }
            if (oldText == null) {
                throw new IllegalArgumentException("oldText 不能为 null");
            }
            if (newText == null) {
                throw new IllegalArgumentException("newText 不能为 null");
            }
            if (oldText.isEmpty() && newText.isEmpty()) {
                throw new IllegalArgumentException("oldText 与 newText 不能同时为空");
            }
            if (oldText.equals(newText)) {
                throw new IllegalArgumentException("oldText 与 newText 相同，无需修改: " + path);
            }
        }
    }

    private record Snapshot(Path target, boolean existed, String content) {
    }

    private static final int MAX_EDITS = 20;

    private final WorkspaceSandbox sandbox;
    private final Map<String, Snapshot> snapshots = new LinkedHashMap<>();
    private boolean applied;
    private boolean rolledBack;

    public PatchTransaction(WorkspaceSandbox sandbox) {
        this.sandbox = Objects.requireNonNull(sandbox, "sandbox");
    }

    public List<String> apply(List<Edit> edits) {
        if (edits == null || edits.isEmpty()) {
            throw new IllegalArgumentException("edits 不能为空");
        }
        if (edits.size() > MAX_EDITS) {
            throw new IllegalArgumentException("单次补丁最多 " + MAX_EDITS + " 处修改");
        }
        if (applied || rolledBack) {
            throw new IllegalStateException("事务已结束，请创建新的 PatchTransaction");
        }
        try {
            for (Edit edit : edits) {
                Path target = sandbox.resolveWrite(edit.path());
                String relative = sandbox.relative(target);
                if (!snapshots.containsKey(relative)) {
                    if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                        snapshots.put(relative, new Snapshot(target, true,
                                Files.readString(target, StandardCharsets.UTF_8)));
                    } else {
                        snapshots.put(relative, new Snapshot(target, false, null));
                    }
                }
                String current = Files.exists(target, LinkOption.NOFOLLOW_LINKS)
                        ? Files.readString(target, StandardCharsets.UTF_8)
                        : null;
                String updated = computeUpdated(edit, current);
                Files.writeString(target, updated, StandardCharsets.UTF_8);
            }
            applied = true;
            return List.copyOf(snapshots.keySet());
        } catch (IOException e) {
            restoreQuietly(e);
            throw new UncheckedIOException("应用补丁失败，已回滚: " + e.getMessage(), e);
        } catch (RuntimeException e) {
            restoreQuietly(e);
            throw e;
        }
    }

    /** 成功应用后回滚：恢复原有文件内容，删除事务新建的文件。 */
    public void rollback() {
        if (!applied) {
            throw new IllegalStateException("事务尚未成功应用");
        }
        if (rolledBack) {
            return;
        }
        try {
            restoreSnapshots();
            rolledBack = true;
        } catch (IOException e) {
            throw new UncheckedIOException("回滚失败: " + e.getMessage(), e);
        }
    }

    public List<String> changedFiles() {
        return List.copyOf(snapshots.keySet());
    }

    public boolean isApplied() {
        return applied;
    }

    public boolean isRolledBack() {
        return rolledBack;
    }

    private static String computeUpdated(Edit edit, String current) {
        if (edit.oldText().isEmpty()) {
            if (current != null) {
                throw new IllegalArgumentException("oldText 为空时目标文件必须不存在: " + edit.path());
            }
            return edit.newText();
        }
        if (current == null) {
            throw new IllegalArgumentException("文件不存在: " + edit.path());
        }
        int first = current.indexOf(edit.oldText());
        if (first < 0) {
            throw new IllegalArgumentException("未找到 oldText: " + edit.path());
        }
        if (current.indexOf(edit.oldText(), first + 1) >= 0) {
            throw new IllegalArgumentException("oldText 匹配多处，请提供更精确的上下文: " + edit.path());
        }
        return current.substring(0, first) + edit.newText()
                + current.substring(first + edit.oldText().length());
    }

    private void restoreQuietly(Throwable original) {
        try {
            restoreSnapshots();
            rolledBack = true;
        } catch (IOException restoreError) {
            original.addSuppressed(restoreError);
        }
    }

    private void restoreSnapshots() throws IOException {
        List<Map.Entry<String, Snapshot>> entries = new ArrayList<>(snapshots.entrySet());
        Collections.reverse(entries);
        for (Map.Entry<String, Snapshot> entry : entries) {
            Snapshot snapshot = entry.getValue();
            if (snapshot.existed()) {
                Files.writeString(snapshot.target(), snapshot.content(), StandardCharsets.UTF_8);
            } else {
                Files.deleteIfExists(snapshot.target());
            }
        }
    }
}
