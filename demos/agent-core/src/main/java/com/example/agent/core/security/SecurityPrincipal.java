package com.example.agent.core.security;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 调用者身份：主体 + 租户 + 角色。
 * 角色用于工具白名单；租户用于审计与对象级权限校验（业务工具内仍需校验数据归属）。
 */
public record SecurityPrincipal(String subject, String tenantId, Set<String> roles) {

    public SecurityPrincipal {
        requireText(subject, "subject");
        requireText(tenantId, "tenantId");
        if (roles == null) {
            throw new IllegalArgumentException("roles 不能为 null");
        }
        Set<String> copy = new LinkedHashSet<>();
        for (String role : roles) {
            requireText(role, "role");
            copy.add(role);
        }
        roles = Collections.unmodifiableSet(copy);
    }

    public static SecurityPrincipal of(String subject, String tenantId, String... roles) {
        Set<String> roleSet = new LinkedHashSet<>();
        if (roles != null) {
            for (String role : roles) {
                roleSet.add(role);
            }
        }
        return new SecurityPrincipal(subject, tenantId, roleSet);
    }

    public boolean hasRole(String role) {
        return role != null && roles.contains(role);
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
