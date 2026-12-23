package com.example.agent.core.reliability;

import java.time.Duration;

/**
 * 重试策略：最大尝试次数（含首次）+ 指数退避上限。
 */
public final class RetryPolicy {

    private final int maxAttempts;
    private final Duration initialBackoff;
    private final double multiplier;
    private final Duration maxBackoff;

    public RetryPolicy(int maxAttempts, Duration initialBackoff,
                       double multiplier, Duration maxBackoff) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts 必须 >= 1");
        }
        if (initialBackoff == null || initialBackoff.isNegative()) {
            throw new IllegalArgumentException("initialBackoff 不能为负");
        }
        if (!Double.isFinite(multiplier) || multiplier < 1.0) {
            throw new IllegalArgumentException("multiplier 必须 >= 1.0");
        }
        if (maxBackoff == null || maxBackoff.compareTo(initialBackoff) < 0) {
            throw new IllegalArgumentException("maxBackoff 不能小于 initialBackoff");
        }
        this.maxAttempts = maxAttempts;
        this.initialBackoff = initialBackoff;
        this.multiplier = multiplier;
        this.maxBackoff = maxBackoff;
    }

    public int maxAttempts() {
        return maxAttempts;
    }

    public Duration initialBackoff() {
        return initialBackoff;
    }

    public double multiplier() {
        return multiplier;
    }

    public Duration maxBackoff() {
        return maxBackoff;
    }

    /** 第 failedAttempt 次失败后的等待时间（1 起算），指数增长并封顶。 */
    public Duration backoffForAttempt(int failedAttempt) {
        if (failedAttempt < 1) {
            throw new IllegalArgumentException("failedAttempt 必须 >= 1");
        }
        double factor = Math.pow(multiplier, failedAttempt - 1);
        double nanos = initialBackoff.toNanos() * factor;
        long capped = (long) Math.min(maxBackoff.toNanos(), nanos);
        return Duration.ofNanos(Math.max(0L, capped));
    }
}
