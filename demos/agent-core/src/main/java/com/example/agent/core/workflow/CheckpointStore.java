package com.example.agent.core.workflow;

import java.util.Optional;

/**
 * 断点存储：可替换为内存、本地文件、数据库等实现。
 */
public interface CheckpointStore {

    void save(Checkpoint checkpoint);

    Optional<Checkpoint> load(String runId);
}
