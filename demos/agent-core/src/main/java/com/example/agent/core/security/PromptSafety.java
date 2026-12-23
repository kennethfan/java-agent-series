package com.example.agent.core.security;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 不可信内容的提示安全工具：
 * - wrap：用固定标签包住数据并转义尖括号/&，防止伪造闭合标签（软边界，不是绝对防注入）；
 * - suspiciousSignals：扫描常见注入话术，用于告警/审计/加严策略，不能单独当权限控制。
 */
public final class PromptSafety {

    private static final Pattern LABEL = Pattern.compile("[A-Za-z0-9_-]{1,32}");
    private static final Pattern SUSPICIOUS = Pattern.compile(
            "(?i)(ignore\\s+(all\\s+|any\\s+)?(previous|prior|above)\\s+instructions?"
                    + "|ignore\\s+the\\s+above"
                    + "|忽略(之前|以上|前面|先前)(的)?(所有|一切)?(指令|规则|要求)"
                    + "|无视(之前|以上|前面|先前)(的)?(所有|一切)?(指令|规则|要求)"
                    + "|system\\s+prompt|系统提示词|系统指令"
                    + "|developer\\s+mode|开发者模式"
                    + "|reveal\\s+(the\\s+)?(secret|system\\s+prompt)"
                    + "|<\\|.{1,40}?\\|>)");

    private PromptSafety() {
    }

    public static String wrap(String label, String untrusted) {
        if (label == null || !LABEL.matcher(label).matches()) {
            throw new IllegalArgumentException("label 只能包含字母/数字/下划线/短横线，长度 1-32");
        }
        String safe = untrusted == null ? "" : untrusted
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
        return "<untrusted source=\"" + label + "\">\n" + safe + "\n</untrusted>";
    }

    public static List<String> suspiciousSignals(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        Matcher matcher = SUSPICIOUS.matcher(text);
        Set<String> signals = new LinkedHashSet<>();
        while (matcher.find()) {
            signals.add(matcher.group().trim());
        }
        return List.copyOf(new ArrayList<>(signals));
    }
}
