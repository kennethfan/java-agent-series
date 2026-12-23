package com.example.agent.x02;

import com.example.agent.core.model.ToolCall;
import com.example.agent.core.tool.SideEffect;
import com.example.agent.core.tool.Tool;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StructuredToolFanOutTest {

    private final ToolRegistry registry = new ToolRegistry(new ObjectMapper());

    @Test
    @Timeout(15)
    void allOrNothingFansOutConcurrentlyAndKeepsInputOrder() throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(3);
        for (int i = 1; i <= 3; i++) {
            String name = "s" + i;
            int value = i;
            registry.register(TestTools.tool(name, SideEffect.READ_ONLY, true, args -> {
                try {
                    barrier.await(2, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new RuntimeException("并发 barrier 未通过", e);
                }
                return "v" + value + ":" + Thread.currentThread().isVirtual();
            }));
        }
        List<String> results = StructuredToolFanOut.executeAllOrNothing(registry,
                List.of(TestTools.call("c1", "s1"), TestTools.call("c2", "s2"), TestTools.call("c3", "s3")),
                Duration.ofSeconds(3));
        assertEquals(List.of("v1:true", "v2:true", "v3:true"), results);
    }

    @Test
    @Timeout(15)
    void failureCancelsSiblingsAndFailsFast() throws Exception {
        CountDownLatch slowStarted = new CountDownLatch(1);
        CountDownLatch slowInterrupted = new CountDownLatch(1);
        registry.register(TestTools.tool("slow", SideEffect.READ_ONLY, true, args -> {
            slowStarted.countDown();
            try {
                Thread.sleep(5_000);
                return "slow-done";
            } catch (InterruptedException e) {
                slowInterrupted.countDown();
                Thread.currentThread().interrupt();
                return "slow-interrupted";
            }
        }));
        registry.register(TestTools.tool("failing", SideEffect.READ_ONLY, true, args -> {
            try {
                if (!slowStarted.await(2, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("slow 侧未启动");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("failing 被中断", e);
            }
            throw new IllegalStateException("boom");
        }));

        ExecutionException thrown = assertThrows(ExecutionException.class,
                () -> StructuredToolFanOut.executeAllOrNothing(registry,
                        List.of(TestTools.call("c1", "slow"), TestTools.call("c2", "failing")),
                        Duration.ofSeconds(3)));
        assertTrue(thrown.getCause().getMessage().contains("boom"), thrown.getCause().getMessage());
        assertTrue(slowInterrupted.await(2, TimeUnit.SECONDS), "失败应取消仍在运行的同伴");
    }

    @Test
    @Timeout(15)
    void firstSuccessReturnsWinnerAndCancelsLosers() throws Exception {
        CountDownLatch slowStarted = new CountDownLatch(1);
        CountDownLatch slowInterrupted = new CountDownLatch(1);
        Callable<String> slow = () -> {
            slowStarted.countDown();
            try {
                Thread.sleep(5_000);
                return "slow";
            } catch (InterruptedException e) {
                slowInterrupted.countDown();
                throw e;
            }
        };
        Callable<String> fast = () -> {
            if (!slowStarted.await(2, TimeUnit.SECONDS)) {
                throw new IllegalStateException("slow 未启动");
            }
            return "fast";
        };

        String winner = StructuredToolFanOut.firstSuccess(List.of(slow, fast), Duration.ofSeconds(3));
        assertEquals("fast", winner);
        assertTrue(slowInterrupted.await(2, TimeUnit.SECONDS), "获胜后应取消慢来源");
    }

    @Test
    @Timeout(15)
    void allOrNothingTimeoutCancelsChildren() throws Exception {
        CountDownLatch started = new CountDownLatch(2);
        CountDownLatch interrupted = new CountDownLatch(2);
        registry.register(TestTools.tool("sleep", SideEffect.READ_ONLY, true, args -> {
            started.countDown();
            try {
                Thread.sleep(5_000);
                return "late";
            } catch (InterruptedException e) {
                interrupted.countDown();
                Thread.currentThread().interrupt();
                return "interrupted";
            }
        }));

        ExecutorService driver = Executors.newSingleThreadExecutor();
        try {
            Future<String> future = driver.submit(() -> {
                try {
                    StructuredToolFanOut.executeAllOrNothing(registry,
                            List.of(TestTools.call("c1", "sleep"), TestTools.call("c2", "sleep")),
                            Duration.ofMillis(300));
                    return "completed";
                } catch (TimeoutException e) {
                    return "timeout";
                }
            });
            assertTrue(started.await(2, TimeUnit.SECONDS));
            assertEquals("timeout", future.get(3, TimeUnit.SECONDS));
            assertTrue(interrupted.await(2, TimeUnit.SECONDS), "超时应取消正在运行的子任务");
        } finally {
            driver.shutdownNow();
        }
    }
}
