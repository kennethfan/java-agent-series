package com.example.agent.core.plan;

import com.example.agent.core.model.ToolCall;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 重复工具调用检测：同一工具 + 归一化参数出现达到 maxRepeats 次时返回 true。
 * 只做词面归一化（去空白），不解析 JSON 字段顺序；生产可先规范化参数 JSON。
 */
public final class LoopDetector {

    private final int maxRepeats;
    private final Map<String, Integer> counts = new LinkedHashMap<>();

    public LoopDetector(int maxRepeats) {
        if (maxRepeats < 1) {
            throw new IllegalArgumentException("maxRepeats 必须 >= 1");
        }
        this.maxRepeats = maxRepeats;
    }

    /** 记录一次调用；返回 true 表示该调用已达到重复阈值。 */
    public boolean record(ToolCall call) {
        if (call == null || call.function() == null) {
            return false;
        }
        String signature = signature(call);
        int count = counts.merge(signature, 1, Integer::sum);
        return count >= maxRepeats;
    }

    public void reset() {
        counts.clear();
    }

    public int maxRepeats() {
        return maxRepeats;
    }

    private static String signature(ToolCall call) {
        String args = call.function().arguments() == null
                ? "" : call.function().arguments().replaceAll("\\s+", "");
        return call.function().name() + "|" + args;
    }
}
