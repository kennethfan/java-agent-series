package com.example.agent.a13;

import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Computer Use 示例护栏：把模型给出的网格坐标映射为屏幕像素，并限制文本长度、按键组合与等待时间。
 * 演示“模型输出坐标/动作 → 本地校验后映射”的模式；不包含真实屏幕捕获、鼠标键盘控制与审批。
 * 生产还需受限 VM/专用账户、动作审批、可中断循环、截图隐私处理与重试上限。
 */
public final class ComputerUseGuard {

    public record PixelPoint(int x, int y) {

        public PixelPoint {
            if (x < 0 || y < 0) {
                throw new IllegalArgumentException("像素坐标不能为负");
            }
        }
    }

    private static final int MAX_WAIT_MILLIS = 60_000;

    private final int screenWidth;
    private final int screenHeight;
    private final int gridWidth;
    private final int gridHeight;
    private final int maxTextLength;
    private final Set<String> allowedKeys;

    /**
     * @param gridWidth  模型坐标网格宽（模型返回 x ∈ [0, gridWidth-1]）
     * @param gridHeight 模型坐标网格高（模型返回 y ∈ [0, gridHeight-1]）
     */
    public ComputerUseGuard(int screenWidth, int screenHeight,
                            int gridWidth, int gridHeight,
                            int maxTextLength, Set<String> allowedKeys) {
        if (screenWidth < 1 || screenHeight < 1 || gridWidth < 1 || gridHeight < 1) {
            throw new IllegalArgumentException("屏幕与网格尺寸必须 >= 1");
        }
        if (maxTextLength < 1) {
            throw new IllegalArgumentException("maxTextLength 必须 >= 1");
        }
        Objects.requireNonNull(allowedKeys, "allowedKeys");
        Set<String> normalized = allowedKeys.stream()
                .map(key -> {
                    if (key == null || key.isBlank()) {
                        throw new IllegalArgumentException("allowedKeys 不能含空值");
                    }
                    return key.trim().toUpperCase(Locale.ROOT);
                })
                .collect(Collectors.toUnmodifiableSet());
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("allowedKeys 不能为空");
        }
        this.screenWidth = screenWidth;
        this.screenHeight = screenHeight;
        this.gridWidth = gridWidth;
        this.gridHeight = gridHeight;
        this.maxTextLength = maxTextLength;
        this.allowedKeys = normalized;
    }

    /** 校验网格坐标并映射到屏幕像素（等比例、clamp 到屏幕边界内）。 */
    public PixelPoint mapClick(int gridX, int gridY) {
        if (gridX < 0 || gridX >= gridWidth || gridY < 0 || gridY >= gridHeight) {
            throw new IllegalArgumentException("坐标越界: (" + gridX + "," + gridY
                    + ")，网格范围 x∈[0," + (gridWidth - 1) + "], y∈[0," + (gridHeight - 1) + "]");
        }
        int x = clamp((int) Math.round(gridX * (double) screenWidth / gridWidth), screenWidth);
        int y = clamp((int) Math.round(gridY * (double) screenHeight / gridHeight), screenHeight);
        return new PixelPoint(x, y);
    }

    /** 文本输入：限制长度并拒绝控制字符（保留换行）。 */
    public String validateType(String text) {
        if (text == null || text.isEmpty()) {
            throw new IllegalArgumentException("输入文本不能为空");
        }
        if (text.length() > maxTextLength) {
            throw new IllegalArgumentException("输入文本过长（最多 " + maxTextLength + " 字符）");
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == 0 || (c < 0x20 && c != '\n')) {
                throw new IllegalArgumentException("输入文本包含不允许的控制字符");
            }
        }
        return text;
    }

    /** 按键/组合键：归一化为大写并检查允许列表。 */
    public String validateKey(String chord) {
        if (chord == null || chord.isBlank()) {
            throw new IllegalArgumentException("按键不能为空");
        }
        String normalized = chord.trim().toUpperCase(Locale.ROOT);
        if (!allowedKeys.contains(normalized)) {
            throw new IllegalArgumentException("不允许的按键组合: " + normalized);
        }
        return normalized;
    }

    public int validateWaitMillis(int millis) {
        if (millis < 0 || millis > MAX_WAIT_MILLIS) {
            throw new IllegalArgumentException("等待时间必须在 0.." + MAX_WAIT_MILLIS + " ms 之间");
        }
        return millis;
    }

    private static int clamp(int value, int limit) {
        return Math.max(0, Math.min(limit - 1, value));
    }
}
