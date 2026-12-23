package com.example.agent.core.tool;

import com.example.agent.core.model.ToolCall;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParallelToolExecutorTest {

    private record Attrs(SideEffect sideEffect, boolean idempotent) implements ToolAttributes {
    }

    @Test
    void readOnlyIdempotentCallsRunInParallelAndKeepOrder() throws Exception {
        Map<String, ToolAttributes> attrs = Map.of(
                "slow_query", new Attrs(SideEffect.READ_ONLY, true));
        CountDownLatch started = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        Function<ToolCall, String> executor = call -> {
            started.countDown();
            try {
                if (!release.await(3, TimeUnit.SECONDS)) {
                    return "ERROR: timeout";
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return "ERROR: interrupted";
            }
            return "ok:" + call.id();
        };

        try (ParallelToolExecutor parallel = new ParallelToolExecutor(executor, attrs, 2)) {
            ExecutorService caller = Executors.newSingleThreadExecutor();
            try {
                Future<List<ParallelToolExecutor.Result>> future = caller.submit(
                        () -> parallel.execute(List.of(
                                call("slow_query", "c1"), call("slow_query", "c2"))));
                assertTrue(started.await(3, TimeUnit.SECONDS), "两个只读工具应并行启动");
                release.countDown();
                List<ParallelToolExecutor.Result> results = future.get(3, TimeUnit.SECONDS);
                assertEquals(List.of("c1", "c2"),
                        results.stream().map(r -> r.call().id()).toList());
                assertEquals("ok:c1", results.get(0).content());
                assertEquals("ok:c2", results.get(1).content());
            } finally {
                caller.shutdownNow();
            }
        }
    }

    @Test
    void batchWithWriteToolFallsBackToSequential() {
        Map<String, ToolAttributes> attrs = Map.of(
                "read_order", new Attrs(SideEffect.READ_ONLY, true),
                "cancel_order", new Attrs(SideEffect.WRITE, false));
        List<String> executed = Collections.synchronizedList(new ArrayList<>());
        Function<ToolCall, String> executor = call -> {
            executed.add(call.function().name());
            return "ok";
        };

        try (ParallelToolExecutor parallel = new ParallelToolExecutor(executor, attrs, 4)) {
            List<ParallelToolExecutor.Result> results = parallel.execute(
                    List.of(call("read_order", "c1"), call("cancel_order", "c2")));
            assertEquals(2, results.size());
        }
        assertEquals(List.of("read_order", "cancel_order"), executed);
    }

    @Test
    void nonIdempotentReadOnlyToolIsNotParallelized() {
        Map<String, ToolAttributes> attrs = Map.of(
                "read_once", new Attrs(SideEffect.READ_ONLY, false));
        List<String> executed = Collections.synchronizedList(new ArrayList<>());
        Function<ToolCall, String> executor = call -> {
            executed.add(call.id());
            return "ok";
        };

        try (ParallelToolExecutor parallel = new ParallelToolExecutor(executor, attrs, 4)) {
            parallel.execute(List.of(call("read_once", "c1"), call("read_once", "c2")));
        }
        assertEquals(List.of("c1", "c2"), executed);
    }

    @Test
    void executionExceptionBecomesErrorTextAndKeepsOrder() {
        Map<String, ToolAttributes> attrs = Map.of(
                "read_fail", new Attrs(SideEffect.READ_ONLY, true));
        Function<ToolCall, String> executor = call -> {
            if ("c1".equals(call.id())) {
                throw new IllegalStateException("炸了");
            }
            return "ok";
        };

        try (ParallelToolExecutor parallel = new ParallelToolExecutor(executor, attrs, 2)) {
            List<ParallelToolExecutor.Result> results = parallel.execute(
                    List.of(call("read_fail", "c1"), call("read_fail", "c2")));
            assertEquals("c1", results.get(0).call().id());
            assertTrue(results.get(0).content().startsWith("ERROR: 工具执行失败"));
            assertEquals("ok", results.get(1).content());
        }
    }

    private static ToolCall call(String name, String id) {
        return new ToolCall(id, "function", new ToolCall.Function(name, "{}"));
    }
}
