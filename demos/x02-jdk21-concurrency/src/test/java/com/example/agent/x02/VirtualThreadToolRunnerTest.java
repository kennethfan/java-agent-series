package com.example.agent.x02;

import com.example.agent.core.model.ToolCall;
import com.example.agent.core.tool.ParallelToolExecutor;
import com.example.agent.core.tool.SideEffect;
import com.example.agent.core.tool.Tool;
import com.example.agent.core.tool.ToolAttributes;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VirtualThreadToolRunnerTest {

    private final ToolRegistry registry = new ToolRegistry(new ObjectMapper());
    private final Map<String, ToolAttributes> attributes = new LinkedHashMap<>();

    @Test
    @Timeout(15)
    void readOnlyBatchRunsConcurrentlyOnVirtualThreadsAndKeepsOrder() throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(3);
        for (int i = 1; i <= 3; i++) {
            String name = "t" + i;
            int value = i;
            register(TestTools.tool(name, SideEffect.READ_ONLY, true, args -> {
                try {
                    barrier.await(2, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new RuntimeException("并发 barrier 未通过", e);
                }
                return name + ":" + value + ":" + Thread.currentThread().isVirtual();
            }), SideEffect.READ_ONLY, true);
        }
        List<ToolCall> calls = List.of(
                TestTools.call("c1", "t1"), TestTools.call("c2", "t2"), TestTools.call("c3", "t3"));

        try (VirtualThreadToolRunner runner = new VirtualThreadToolRunner(
                registry, attributes, 3, Duration.ofSeconds(3))) {
            List<ParallelToolExecutor.Result> results = runner.execute(calls);
            assertEquals(List.of("c1", "c2", "c3"),
                    results.stream().map(result -> result.call().id()).toList());
            assertEquals(List.of("t1:1:true", "t2:2:true", "t3:3:true"),
                    results.stream().map(ParallelToolExecutor.Result::content).toList());
        }
    }

    @Test
    @Timeout(15)
    void limitsInFlightCallsWithSemaphore() throws Exception {
        AtomicInteger active = new AtomicInteger();
        AtomicInteger peak = new AtomicInteger();
        CountDownLatch enteredTwo = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        register(TestTools.tool("block", SideEffect.READ_ONLY, true, args -> {
            int now = active.incrementAndGet();
            peak.accumulateAndGet(now, Math::max);
            enteredTwo.countDown();
            try {
                release.await(3, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("interrupted", e);
            } finally {
                active.decrementAndGet();
            }
            return "ok";
        }), SideEffect.READ_ONLY, true);
        List<ToolCall> calls = List.of(
                TestTools.call("c1", "block"), TestTools.call("c2", "block"),
                TestTools.call("c3", "block"), TestTools.call("c4", "block"));

        ExecutorService driver = Executors.newSingleThreadExecutor();
        try (VirtualThreadToolRunner runner = new VirtualThreadToolRunner(
                registry, attributes, 2, Duration.ofSeconds(3))) {
            Future<List<ParallelToolExecutor.Result>> future = driver.submit(() -> runner.execute(calls));
            assertTrue(enteredTwo.await(2, TimeUnit.SECONDS));
            Thread.sleep(150);
            assertEquals(2, peak.get(), "maxInFlight=2 时不应有第 3 个调用进入下游");
            release.countDown();
            List<ParallelToolExecutor.Result> results = future.get(3, TimeUnit.SECONDS);
            assertEquals(4, results.size());
            assertTrue(results.stream().allMatch(result -> "ok".equals(result.content())));
            assertEquals(2, peak.get());
        } finally {
            release.countDown();
            driver.shutdownNow();
        }
    }

    @Test
    @Timeout(15)
    void timesOutAndInterruptsHangingTool() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        register(TestTools.tool("hang", SideEffect.READ_ONLY, true, args -> {
            started.countDown();
            try {
                release.await();
                return "late";
            } catch (InterruptedException e) {
                interrupted.countDown();
                Thread.currentThread().interrupt();
                return "interrupted";
            }
        }), SideEffect.READ_ONLY, true);
        register(TestTools.tool("fast", SideEffect.READ_ONLY, true, args -> "fast"),
                SideEffect.READ_ONLY, true);

        ExecutorService driver = Executors.newSingleThreadExecutor();
        try (VirtualThreadToolRunner runner = new VirtualThreadToolRunner(
                registry, attributes, 2, Duration.ofMillis(250))) {
            Future<List<ParallelToolExecutor.Result>> future = driver.submit(() -> runner.execute(List.of(
                    TestTools.call("c1", "fast"), TestTools.call("c2", "hang"))));
            assertTrue(started.await(2, TimeUnit.SECONDS));
            List<ParallelToolExecutor.Result> results = future.get(3, TimeUnit.SECONDS);
            assertEquals("fast", results.get(0).content());
            assertTrue(results.get(1).content().startsWith("ERROR:"), results.get(1).content());
            assertTrue(results.get(1).content().contains("超时"), results.get(1).content());
            assertTrue(interrupted.await(2, TimeUnit.SECONDS));
        } finally {
            release.countDown();
            driver.shutdownNow();
        }
    }

    @Test
    @Timeout(15)
    void serializesUnsafeBatchWhenAnyCallIsWrite() throws Exception {
        List<String> trace = Collections.synchronizedList(new ArrayList<>());
        AtomicInteger active = new AtomicInteger();
        AtomicInteger peak = new AtomicInteger();
        register(TestTools.tool("read", SideEffect.READ_ONLY, true, args -> {
            int now = active.incrementAndGet();
            peak.accumulateAndGet(now, Math::max);
            trace.add("read");
            try {
                Thread.sleep(40);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                active.decrementAndGet();
            }
            return "read-ok";
        }), SideEffect.READ_ONLY, true);
        register(TestTools.tool("write", SideEffect.WRITE, false, args -> {
            int now = active.incrementAndGet();
            peak.accumulateAndGet(now, Math::max);
            trace.add("write");
            try {
                Thread.sleep(40);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                active.decrementAndGet();
            }
            return "write-ok";
        }), SideEffect.WRITE, false);

        try (VirtualThreadToolRunner runner = new VirtualThreadToolRunner(
                registry, attributes, 3, Duration.ofSeconds(3))) {
            List<ParallelToolExecutor.Result> results = runner.execute(List.of(
                    TestTools.call("c1", "read"),
                    TestTools.call("c2", "write"),
                    TestTools.call("c3", "read")));
            assertEquals(List.of("read-ok", "write-ok", "read-ok"),
                    results.stream().map(ParallelToolExecutor.Result::content).toList());
            assertEquals(List.of("read", "write", "read"), trace);
            assertEquals(1, peak.get());
        }
    }

    private void register(Tool tool, SideEffect sideEffect, boolean idempotent) {
        registry.register(tool);
        attributes.put(tool.name(), TestTools.attrs(sideEffect, idempotent));
    }
}
