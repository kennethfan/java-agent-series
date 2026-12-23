package com.example.agent.core.reliability;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 线程安全的内存用量账本：按模型登记单价，记录实际 token 成本；
 * 响应缺少 usage 时记录为未计费请求，不把估算混进账单口径。
 */
public final class CostTracker {

    private final Map<String, ModelPricing> pricing = new LinkedHashMap<>();
    private long requests;
    private long unbilledRequests;
    private long inputTokens;
    private long outputTokens;
    private BigDecimal totalCostUsd = BigDecimal.ZERO;

    public synchronized void register(ModelPricing modelPricing) {
        Objects.requireNonNull(modelPricing, "modelPricing");
        pricing.put(modelPricing.model(), modelPricing);
    }

    public synchronized BigDecimal record(String model, long inputTokens, long outputTokens) {
        if (inputTokens < 0 || outputTokens < 0) {
            throw new IllegalArgumentException("token 数不能为负");
        }
        ModelPricing modelPricing = pricing.get(model);
        if (modelPricing == null) {
            throw new IllegalArgumentException("未注册模型单价: " + model);
        }
        BigDecimal cost = modelPricing.costUsd(inputTokens, outputTokens);
        requests++;
        this.inputTokens += inputTokens;
        this.outputTokens += outputTokens;
        totalCostUsd = totalCostUsd.add(cost);
        return cost;
    }

    public synchronized void recordUnbilled() {
        requests++;
        unbilledRequests++;
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(requests, unbilledRequests, inputTokens, outputTokens, totalCostUsd);
    }

    public record Snapshot(long requests, long unbilledRequests, long inputTokens,
                           long outputTokens, BigDecimal totalCostUsd) {

        public Snapshot {
            if (requests < 0 || unbilledRequests < 0 || inputTokens < 0 || outputTokens < 0) {
                throw new IllegalArgumentException("用量统计不能为负");
            }
            if (totalCostUsd == null) {
                throw new IllegalArgumentException("totalCostUsd 不能为 null");
            }
        }
    }
}
