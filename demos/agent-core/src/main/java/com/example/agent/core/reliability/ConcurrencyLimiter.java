package com.example.agent.core.reliability;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * 并发限制器：限制同时进行的模型调用数；tryAcquire 非阻塞，acquire(timeout) 可选等待。
 * 调用方必须在 finally 中 release，避免许可泄漏。
 */
public final class ConcurrencyLimiter {

    private final int maxConcurrent;
    private final Semaphore permits;

    public ConcurrencyLimiter(int maxConcurrent) {
        if (maxConcurrent < 1) {
            throw new IllegalArgumentException("maxConcurrent 必须 >= 1");
        }
        this.maxConcurrent = maxConcurrent;
        this.permits = new Semaphore(maxConcurrent, true);
    }

    public boolean tryAcquire() {
        return permits.tryAcquire();
    }

    public boolean acquire(Duration timeout) throws InterruptedException {
        if (timeout == null || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout 不能为负");
        }
        return permits.tryAcquire(timeout.toNanos(), TimeUnit.NANOSECONDS);
    }

    public void release() {
        permits.release();
    }

    public int availablePermits() {
        return permits.availablePermits();
    }

    public int maxConcurrent() {
        return maxConcurrent;
    }
}
