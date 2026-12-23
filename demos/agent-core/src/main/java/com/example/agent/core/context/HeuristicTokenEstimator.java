package com.example.agent.core.context;

/**
 * 启发式 token 估算：汉字约 1.2 token/字，其它字符约 4 字符/token。
 * 只用于预算判断，精度不如真实 tokenizer，但离线、可解释、无外部依赖。
 */
public final class HeuristicTokenEstimator implements TokenEstimator {

    @Override
    public int estimate(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        double cjk = 0;
        double other = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x4e00 && c <= 0x9fff) {
                cjk += 1.2;
            } else if (c == '\n' || c == '\r') {
                other += 0.25;
            } else {
                other += 1;
            }
        }
        return Math.max(1, (int) Math.ceil(cjk + other / 4.0));
    }
}
