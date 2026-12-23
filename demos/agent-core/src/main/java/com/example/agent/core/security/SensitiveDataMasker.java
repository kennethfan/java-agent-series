package com.example.agent.core.security;

import java.util.regex.Pattern;

/**
 * 对日志、工具输出、审批摘要中的常见敏感信息做脱敏。
 * 脱敏是最后一道展示/日志防线，不是访问控制：不需要给模型的原始数据应在源头就不取。
 */
public final class SensitiveDataMasker {

    private static final Pattern API_KEY = Pattern.compile("sk-[A-Za-z0-9_-]{8,}");
    private static final Pattern ID_CARD = Pattern.compile("(?<!\\d)\\d{17}[\\dXx](?!\\d)");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    private static final Pattern EMAIL = Pattern.compile(
            "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    public String mask(String text) {
        if (text == null) {
            return null;
        }
        String masked = API_KEY.matcher(text).replaceAll("[REDACTED:api_key]");
        masked = ID_CARD.matcher(masked).replaceAll("[REDACTED:id_card]");
        masked = PHONE.matcher(masked).replaceAll("[REDACTED:phone]");
        masked = EMAIL.matcher(masked).replaceAll("[REDACTED:email]");
        return masked;
    }
}
