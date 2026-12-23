package com.example.agent.core.security;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 角色到工具的白名单策略：默认拒绝，只有显式授权的角色-工具组合才允许调用。
 * 安全决策必须留在本地代码中，不能由模型输出或提示词决定。
 */
public final class ToolPolicy {

    private final Map<String, Set<String>> allowedToolsByRole;

    private ToolPolicy(Builder builder) {
        Map<String, Set<String>> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Set<String>> entry : builder.allowed.entrySet()) {
            copy.put(entry.getKey(), Collections.unmodifiableSet(new LinkedHashSet<>(entry.getValue())));
        }
        this.allowedToolsByRole = Collections.unmodifiableMap(copy);
    }

    public boolean allows(Set<String> roles, String toolName) {
        if (roles == null || roles.isEmpty() || toolName == null || toolName.isBlank()) {
            return false;
        }
        for (String role : roles) {
            Set<String> tools = allowedToolsByRole.get(role);
            if (tools != null && tools.contains(toolName)) {
                return true;
            }
        }
        return false;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {

        private final Map<String, Set<String>> allowed = new LinkedHashMap<>();

        public Builder allow(String role, String toolName) {
            if (role == null || role.isBlank()) {
                throw new IllegalArgumentException("role 不能为空");
            }
            if (toolName == null || toolName.isBlank()) {
                throw new IllegalArgumentException("toolName 不能为空");
            }
            allowed.computeIfAbsent(role, key -> new LinkedHashSet<>()).add(toolName);
            return this;
        }

        public ToolPolicy build() {
            return new ToolPolicy(this);
        }
    }
}
