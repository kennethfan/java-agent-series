package com.example.agent.core.reliability;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * 模型单价（USD / 百万 token）。用 BigDecimal 计算成本，金额保留 8 位小数（HALF_UP）。
 * 单价必须来自配置或账单口径，不要把价格写死在代码里。
 */
public record ModelPricing(String model, BigDecimal inputUsdPerMillion,
                           BigDecimal outputUsdPerMillion) {

    private static final BigDecimal ONE_MILLION = new BigDecimal("1000000");
    private static final int COST_SCALE = 8;

    public ModelPricing {
        if (model == null || model.isBlank()) {
            throw new IllegalArgumentException("model 不能为空");
        }
        if (inputUsdPerMillion == null || outputUsdPerMillion == null) {
            throw new IllegalArgumentException("单价不能为 null");
        }
        if (inputUsdPerMillion.signum() < 0 || outputUsdPerMillion.signum() < 0) {
            throw new IllegalArgumentException("单价不能为负");
        }
    }

    public BigDecimal costUsd(long inputTokens, long outputTokens) {
        if (inputTokens < 0 || outputTokens < 0) {
            throw new IllegalArgumentException("token 数不能为负");
        }
        BigDecimal inputCost = BigDecimal.valueOf(inputTokens).multiply(inputUsdPerMillion);
        BigDecimal outputCost = BigDecimal.valueOf(outputTokens).multiply(outputUsdPerMillion);
        return inputCost.add(outputCost).divide(ONE_MILLION, COST_SCALE, RoundingMode.HALF_UP);
    }
}
