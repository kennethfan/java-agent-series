package com.example.agent.core.security;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 内存审计日志：便于示例与单测查看记录。
 */
public final class InMemoryAuditLog implements AuditLog {

    private final List<AuditEvent> events = new CopyOnWriteArrayList<>();

    @Override
    public void record(AuditEvent event) {
        events.add(Objects.requireNonNull(event, "event"));
    }

    public List<AuditEvent> events() {
        return List.copyOf(events);
    }

    public List<AuditEvent> events(AuditEvent.Kind kind) {
        Objects.requireNonNull(kind, "kind");
        return events.stream().filter(event -> event.kind() == kind).toList();
    }

    public long count(AuditEvent.Kind kind) {
        return events(kind).size();
    }
}
