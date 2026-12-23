package com.example.agent.core.reliability;

import com.example.agent.core.llm.ModelCallException;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CircuitBreakerTest {

    @Test
    void opensAfterThresholdAndHalfOpenProbeRecoversOrReopens() {
        long[] now = {0L};
        CircuitBreaker breaker = new CircuitBreaker(2, Duration.ofSeconds(1), () -> now[0]);

        breaker.beforeCall();
        breaker.recordFailure();
        assertEquals(CircuitBreaker.State.CLOSED, breaker.state());

        breaker.beforeCall();
        breaker.recordFailure();
        assertEquals(CircuitBreaker.State.OPEN, breaker.state());

        ModelCallException open = assertThrows(ModelCallException.class, breaker::beforeCall);
        assertEquals(ModelCallException.Kind.CIRCUIT_OPEN, open.kind());

        now[0] = 1_000_000_000L;
        breaker.beforeCall();
        assertEquals(CircuitBreaker.State.HALF_OPEN, breaker.state());
        assertThrows(ModelCallException.class, breaker::beforeCall);

        breaker.recordSuccess();
        assertEquals(CircuitBreaker.State.CLOSED, breaker.state());

        breaker.recordFailure();
        breaker.recordFailure();
        now[0] = 2_000_000_000L;
        breaker.beforeCall();
        assertEquals(CircuitBreaker.State.HALF_OPEN, breaker.state());
        breaker.recordFailure();
        assertEquals(CircuitBreaker.State.OPEN, breaker.state());
        assertTrue(breaker.consecutiveFailures() >= 2);
    }
}
