package com.example.agent.core.workflow;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Base64;
import java.util.Objects;
import java.util.Optional;

/**
 * 本地 JSON 文件断点存储：每个 runId 一个文件，文件名使用 URL-safe Base64，避免路径穿越。
 * 先写临时文件再原子替换，降低进程崩溃时留下半个 JSON 的概率。
 */
public final class JsonFileCheckpointStore implements CheckpointStore {

    private final Path directory;
    private final ObjectMapper mapper;

    public JsonFileCheckpointStore(Path directory) {
        this(directory, new ObjectMapper());
    }

    JsonFileCheckpointStore(Path directory, ObjectMapper mapper) {
        this.directory = Objects.requireNonNull(directory, "directory");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    @Override
    public void save(Checkpoint checkpoint) {
        Objects.requireNonNull(checkpoint, "checkpoint");
        Path tmp = null;
        try {
            Files.createDirectories(directory);
            Path target = fileFor(checkpoint.runId());
            tmp = Files.createTempFile(directory, "checkpoint-", ".tmp");
            mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), checkpoint);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new IllegalStateException("保存断点失败: " + e.getMessage(), e);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // 临时文件清理失败不覆盖原始异常
                }
            }
        }
    }

    @Override
    public Optional<Checkpoint> load(String runId) {
        if (runId == null || runId.isBlank()) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        Path file = fileFor(runId);
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(mapper.readValue(file.toFile(), Checkpoint.class));
        } catch (IOException e) {
            throw new IllegalStateException("读取断点失败: " + e.getMessage(), e);
        }
    }

    private Path fileFor(String runId) {
        String encoded = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(runId.getBytes(StandardCharsets.UTF_8));
        return directory.resolve(encoded + ".json");
    }
}
