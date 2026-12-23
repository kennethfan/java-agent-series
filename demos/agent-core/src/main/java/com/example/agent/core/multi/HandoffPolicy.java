package com.example.agent.core.multi;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 交接策略：默认拒绝所有 Worker 之间的交接，只允许显式配置的边。
 * 把交接限制成有向白名单，可减少越权转交和无意义的环形交接。
 */
public final class HandoffPolicy {

    private final Map<String, Set<String>> allowed;

    private HandoffPolicy(Builder builder) {
        Map<String, Set<String>> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Set<String>> entry : builder.allowed.entrySet()) {
            copy.put(entry.getKey(), Set.copyOf(entry.getValue()));
        }
        this.allowed = Map.copyOf(copy);
    }

    public boolean allows(String from, String to) {
        if (from == null || from.isBlank() || to == null || to.isBlank()) {
            return false;
        }
        Set<String> targets = allowed.get(from);
        return targets != null && targets.contains(to);
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {

        private final Map<String, Set<String>> allowed = new LinkedHashMap<>();

        public Builder allow(String from, String to) {
            if (from == null || from.isBlank() || to == null || to.isBlank()) {
                throw new IllegalArgumentException("交接的 from/to 不能为空");
            }
            if (from.equals(to)) {
                throw new IllegalArgumentException("不允许自己交接给自己: " + from);
            }
            allowed.computeIfAbsent(from, key -> new LinkedHashSet<>()).add(to);
            return this;
        }

        public HandoffPolicy build() {
            return new HandoffPolicy(this);
        }
    }
}
