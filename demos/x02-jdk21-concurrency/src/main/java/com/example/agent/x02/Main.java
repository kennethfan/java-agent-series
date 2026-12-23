package com.example.agent.x02;

import com.example.agent.core.model.ToolCall;
import com.example.agent.core.tool.ParallelToolExecutor;
import com.example.agent.core.tool.SideEffect;
import com.example.agent.core.tool.Tool;
import com.example.agent.core.tool.ToolAttributes;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import java.io.PrintStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * X2 入口：在 JDK 21 上对比串行 / 虚拟线程并发工具调用，并演示结构化并发扇出。
 * 需要 JDK 21 + --enable-preview（因为 StructuredTaskScope 在 21 中仍是 preview API）；
 * 使用 exec:exec fork 新 JVM，避免 exec:java 运行在未开启 preview 的 Maven JVM 中。
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) throws Exception {
        run(System.out);
    }

    static void run(PrintStream out) throws Exception {
        out.println("Java=" + System.getProperty("java.version") + ", virtualThreadsSupported="
                + (Runtime.version().feature() >= 21));
        ObjectMapper mapper = new ObjectMapper();
        ToolRegistry registry = new ToolRegistry(mapper);
        Map<String, ToolAttributes> attributes = new LinkedHashMap<>();
        register(registry, attributes, new SleepTool("profile", "读取用户画像（模拟 120ms 阻塞 I/O）",
                SideEffect.READ_ONLY, true, 120));
        register(registry, attributes, new SleepTool("orders", "读取订单列表（模拟 120ms 阻塞 I/O）",
                SideEffect.READ_ONLY, true, 120));
        register(registry, attributes, new SleepTool("risk", "读取风控结果（模拟 120ms 阻塞 I/O）",
                SideEffect.READ_ONLY, true, 120));
        register(registry, attributes, new SleepTool("inventory", "读取库存（模拟 120ms 阻塞 I/O）",
                SideEffect.READ_ONLY, true, 120));

        List<ToolCall> calls = List.of(
                call("c1", "profile"),
                call("c2", "orders"),
                call("c3", "risk"),
                call("c4", "inventory"));

        long sequentialStart = System.nanoTime();
        List<String> sequential = new ArrayList<>();
        for (ToolCall call : calls) {
            sequential.add(registry.execute(call));
        }
        long sequentialMs = elapsedMillis(sequentialStart);
        out.println("sequential=" + sequentialMs + "ms -> " + sequential);

        try (VirtualThreadToolRunner runner = new VirtualThreadToolRunner(
                registry, attributes, 4, Duration.ofSeconds(2))) {
            long virtualStart = System.nanoTime();
            List<ParallelToolExecutor.Result> parallel = runner.execute(calls);
            long virtualMs = elapsedMillis(virtualStart);
            List<String> virtualValues = parallel.stream().map(ParallelToolExecutor.Result::content).toList();
            out.println("virtual=" + virtualMs + "ms -> " + virtualValues);
            List<String> virtualOrder = virtualValues.stream().map(value -> value.split(":", 2)[0]).toList();
            List<String> sequentialOrder = sequential.stream().map(value -> value.split(":", 2)[0]).toList();
            out.println("orderPreserved=" + virtualOrder.equals(sequentialOrder));

            List<String> all = StructuredToolFanOut.executeAllOrNothing(registry, calls, Duration.ofSeconds(2));
            out.println("structured-all=" + all);

            List<Callable<String>> sources = List.of(
                    sleepThenReturn(300, "slow-source"),
                    sleepThenReturn(30, "fast-source"));
            String first = StructuredToolFanOut.firstSuccess(sources, Duration.ofSeconds(2));
            out.println("first-success=" + first);
        }
    }

    private static void register(ToolRegistry registry, Map<String, ToolAttributes> attributes, SleepTool tool) {
        registry.register(tool);
        attributes.put(tool.name(), tool);
    }

    private static ToolCall call(String id, String toolName) {
        return new ToolCall(id, "function", new ToolCall.Function(toolName, "{}"));
    }

    private static Callable<String> sleepThenReturn(long millis, String value) {
        return () -> {
            Thread.sleep(millis);
            return value;
        };
    }

    private static long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    private static final class SleepTool implements Tool, ToolAttributes {
        private final String name;
        private final String description;
        private final SideEffect sideEffect;
        private final boolean idempotent;
        private final long sleepMillis;

        private SleepTool(String name, String description, SideEffect sideEffect,
                          boolean idempotent, long sleepMillis) {
            this.name = name;
            this.description = description;
            this.sideEffect = sideEffect;
            this.idempotent = idempotent;
            this.sleepMillis = sleepMillis;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public String description() {
            return description;
        }

        @Override
        public JsonNode parameters() {
            return JsonNodeFactory.instance.objectNode().put("type", "object");
        }

        @Override
        public String execute(JsonNode arguments) throws Exception {
            Thread.sleep(sleepMillis);
            return name + ":" + (Thread.currentThread().isVirtual() ? "virtual" : "platform");
        }

        @Override
        public SideEffect sideEffect() {
            return sideEffect;
        }

        @Override
        public boolean idempotent() {
            return idempotent;
        }
    }
}
