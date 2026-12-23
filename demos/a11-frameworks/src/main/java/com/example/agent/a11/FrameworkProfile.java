package com.example.agent.a11;

import java.util.Objects;

/**
 * 一次选型调研的框架快照：坐标、稳定版本、最低 Java 与定位/注意点。
 * 版本以写作时（2026-12-22）Maven Central 的 release 元数据为准。
 */
public record FrameworkProfile(
        String id,
        String displayName,
        String groupId,
        String artifactId,
        String version,
        int minJava,
        Kind kind,
        String fit,
        String caveat
) {

    public enum Kind {
        FRAMEWORK,
        MODEL_SDK,
        GRAPH
    }

    public FrameworkProfile {
        requireText(id, "id");
        requireText(displayName, "displayName");
        requireText(groupId, "groupId");
        requireText(artifactId, "artifactId");
        requireText(version, "version");
        if (minJava < 8) {
            throw new IllegalArgumentException("minJava 不能小于 8");
        }
        Objects.requireNonNull(kind, "kind");
        if (fit == null || fit.isBlank()) {
            throw new IllegalArgumentException("fit 不能为空");
        }
        caveat = caveat == null ? "" : caveat;
    }

    /** Maven 坐标，例如 org.springframework.ai:spring-ai-openai:2.1.1。 */
    public String coordinate() {
        return groupId + ":" + artifactId + ":" + version;
    }

    public boolean supportsJava(int javaVersion) {
        return javaVersion >= minJava;
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
