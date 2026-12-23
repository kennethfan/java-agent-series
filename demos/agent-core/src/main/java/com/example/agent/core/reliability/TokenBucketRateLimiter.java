package com.example.agent.core.reliability;

import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * 令牌桶限流（单进程）：容量为突发上限，按 refillPerSecond 匀速补充。
 * tryAcquire 不阻塞；分布式多实例需使用集中式限流（如 Redis/网关）。
 */
public final class TokenBucketRateLimiter {

    private final int capacity;
    private final double refillPerSecond;
    private final LongSupplier nanoTime;

    private double tokens;
    private long lastRefillNanos;

    public TokenBucketRateLimiter(int capacity, double refillPerSecond) {
        this(capacity, refillPerSecond, System::nanoTime);
    }

    public TokenBucketRateLimiter(int capacity, double refillPerSecond, LongSupplier nanoTime) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity 必须 >= 1");
        }
        if (!Double.isFinite(refillPerSecond) || refillPerSecond <= 0) {
            throw new IllegalArgumentException("refillPerSecond 必须 > 0");
        }
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
        this.capacity = capacity;
        this.refillPerSecond = refillPerSecond;
        this.tokens = capacity;
        this.lastRefillNanos = nanoTime.getAsLong();
    }

    public synchronized boolean tryAcquire() {
        refill();
        if (tokens >= 1.0) {
            tokens -= 1.0;
            return true;
        }
        return false;
    }

    public synchronized double availableTokens() {
        refill();
        return tokens;
    }

    private void refill() {
        long now = nanoTime.getAsLong();
        long elapsed = now - lastRefillNanos;
        if (elapsed > 0) {
            double added = (elapsed / 1_000_000_000.0) * refillPerSecond;
            tokens = Math.min(capacity, tokens + added);
            lastRefillNanos = now;
        }
    }
}
