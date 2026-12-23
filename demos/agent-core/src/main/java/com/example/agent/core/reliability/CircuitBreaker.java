package com.example.agent.core.reliability;

import com.example.agent.core.llm.ModelCallException;

import java.time.Duration;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * 线程安全的三态熔断器：CLOSED → OPEN（连续失败达阈值）→ HALF_OPEN（探测）→ CLOSED/OPEN。
 * 用 LongSupplier 注入时钟，便于单测；半开状态只允许一个探测调用。
 */
public final class CircuitBreaker {

    public enum State {
        CLOSED, OPEN, HALF_OPEN
    }

    private final int failureThreshold;
    private final Duration openDuration;
    private final LongSupplier nanoTime;

    private State state = State.CLOSED;
    private int consecutiveFailures;
    private long openedAtNanos;
    private boolean halfOpenProbeInFlight;

    public CircuitBreaker(int failureThreshold, Duration openDuration) {
        this(failureThreshold, openDuration, System::nanoTime);
    }

    public CircuitBreaker(int failureThreshold, Duration openDuration, LongSupplier nanoTime) {
        if (failureThreshold < 1) {
            throw new IllegalArgumentException("failureThreshold 必须 >= 1");
        }
        if (openDuration == null || openDuration.isZero() || openDuration.isNegative()) {
            throw new IllegalArgumentException("openDuration 必须大于 0");
        }
        this.failureThreshold = failureThreshold;
        this.openDuration = openDuration;
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
    }

    public synchronized void beforeCall() {
        long now = nanoTime.getAsLong();
        if (state == State.CLOSED) {
            return;
        }
        if (state == State.OPEN) {
            if (now - openedAtNanos >= openDuration.toNanos()) {
                state = State.HALF_OPEN;
                halfOpenProbeInFlight = true;
                return;
            }
            throw new ModelCallException(ModelCallException.Kind.CIRCUIT_OPEN,
                    "熔断器打开，拒绝调用");
        }
        if (halfOpenProbeInFlight) {
            throw new ModelCallException(ModelCallException.Kind.CIRCUIT_OPEN,
                    "熔断半开探测进行中，拒绝并发调用");
        }
        halfOpenProbeInFlight = true;
    }

    public synchronized void recordSuccess() {
        consecutiveFailures = 0;
        state = State.CLOSED;
        halfOpenProbeInFlight = false;
    }

    public synchronized void recordFailure() {
        long now = nanoTime.getAsLong();
        if (state == State.HALF_OPEN) {
            state = State.OPEN;
            openedAtNanos = now;
            halfOpenProbeInFlight = false;
            return;
        }
        if (state == State.CLOSED) {
            consecutiveFailures++;
            if (consecutiveFailures >= failureThreshold) {
                state = State.OPEN;
                openedAtNanos = now;
            }
        }
    }

    public synchronized State state() {
        return state;
    }

    public synchronized int consecutiveFailures() {
        return consecutiveFailures;
    }
}
