package com.example.agent.a10;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.ModelCallException;
import com.example.agent.core.llm.OpenAiCompatibleStreamingClient;
import com.example.agent.core.llm.StreamResult;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.reliability.CachingChatModel;
import com.example.agent.core.reliability.CircuitBreaker;
import com.example.agent.core.reliability.CircuitBreakingChatModel;
import com.example.agent.core.reliability.ConcurrencyLimiter;
import com.example.agent.core.reliability.CostTracker;
import com.example.agent.core.reliability.CostTrackingChatModel;
import com.example.agent.core.reliability.FallbackChatModel;
import com.example.agent.core.reliability.InMemoryResponseCache;
import com.example.agent.core.reliability.ModelPricing;
import com.example.agent.core.reliability.ModelRouter;
import com.example.agent.core.reliability.RetryPolicy;
import com.example.agent.core.reliability.RetryingChatModel;
import com.example.agent.core.reliability.ThrottledChatModel;
import com.example.agent.core.reliability.TimeLimitedChatModel;
import com.example.agent.core.reliability.TokenBucketRateLimiter;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * A10 入口：无需 LLM Key，离线演示流式 SSE、超时/重试、熔断/降级、
 * 限流/并发、缓存、模型路由与 token 成本核算。所有外部依赖（本地 HTTP 服务、时钟）可控。
 */
public class Main {

    public static void main(String[] args) throws Exception {
        streamingDemo();
        retryAndTimeoutDemo();
        circuitAndFallbackDemo();
        throttleAndCacheDemo();
        routerAndCostDemo();
    }

    private static void streamingDemo() throws Exception {
        System.out.println("=== 1. SSE 流式：本地回环 HTTP 服务（无需外部 Key）===");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/chat/completions", Main::handleSse);
        server.start();
        try {
            int port = server.getAddress().getPort();
            OpenAiCompatibleStreamingClient client = new OpenAiCompatibleStreamingClient(
                    "http://127.0.0.1:" + port, "demo-key", "demo-model",
                    Duration.ofSeconds(2), Duration.ofSeconds(5));
            StringBuilder deltas = new StringBuilder();
            StreamResult result = client.stream(List.of(Message.user("你好")), List.of(),
                    deltas::append);
            System.out.println("增量回调: " + deltas);
            System.out.println("累计结果: content=" + result.content()
                    + ", finish=" + result.finishReason()
                    + ", toolCalls=" + result.toolCalls().size());
        } finally {
            server.stop(0);
        }
    }

    private static void handleSse(HttpExchange exchange) throws IOException {
        exchange.getRequestBody().readAllBytes();
        String[] events = {
                "data: {\"choices\":[{\"delta\":{\"content\":\"流式\"},\"finish_reason\":null}]}\n\n",
                "data: {\"choices\":[{\"delta\":{\"content\":\"输出\"},\"finish_reason\":null}]}\n\n",
                "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n",
                "data: [DONE]\n\n"
        };
        exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
        exchange.sendResponseHeaders(200, 0);
        try (OutputStream out = exchange.getResponseBody()) {
            for (String event : events) {
                out.write(event.getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
        }
    }

    private static void retryAndTimeoutDemo() throws Exception {
        System.out.println("\n=== 2. 超时 + 重试：第 3 次成功 ===");
        AtomicInteger attempts = new AtomicInteger();
        ChatModel flaky = (messages, tools) -> {
            if (attempts.incrementAndGet() < 3) {
                throw new ModelCallException(ModelCallException.Kind.SERVER_ERROR, "模拟 503");
            }
            return reply("重试后成功");
        };
        RetryPolicy policy = new RetryPolicy(3, Duration.ofMillis(100), 2.0,
                Duration.ofMillis(300));
        List<Duration> slept = new ArrayList<>();
        try (TimeLimitedChatModel limited = new TimeLimitedChatModel(
                flaky, Duration.ofMillis(500))) {
            RetryingChatModel retry = new RetryingChatModel(limited, policy, slept::add);
            ChatResponse response = retry.chat(List.of(Message.user("hi")), List.of());
            System.out.println("尝试次数=" + attempts.get() + ", 退避=" + slept
                    + ", 回答=" + response.firstMessage().content());
        }
        ChatModel slow = (messages, tools) -> {
            sleepQuietly(200);
            return reply("late");
        };
        try (TimeLimitedChatModel limited = new TimeLimitedChatModel(
                slow, Duration.ofMillis(40))) {
            try {
                limited.chat(List.of(Message.user("slow")), List.of());
            } catch (ModelCallException e) {
                System.out.println("超时: kind=" + e.kind() + ", message=" + e.getMessage());
            }
        }
    }

    private static void circuitAndFallbackDemo() {
        System.out.println("\n=== 3. 熔断 + 降级：快速失败并切备用 ===");
        long[] clock = {0L};
        CircuitBreaker breaker = new CircuitBreaker(2, Duration.ofSeconds(1), () -> clock[0]);
        AtomicInteger primaryCalls = new AtomicInteger();
        AtomicBoolean recover = new AtomicBoolean(false);
        ChatModel primary = (messages, tools) -> {
            primaryCalls.incrementAndGet();
            if (!recover.get()) {
                throw new ModelCallException(ModelCallException.Kind.SERVER_ERROR, "主模型 503");
            }
            return reply("主模型恢复");
        };
        ChatModel backup = (messages, tools) -> reply("备用模型兜底");
        ChatModel resilient = new FallbackChatModel(
                new CircuitBreakingChatModel(primary, breaker), backup);

        for (int i = 1; i <= 3; i++) {
            String answer = resilient.chat(List.of(Message.user("第" + i + "次")), List.of())
                    .firstMessage().content();
            System.out.println("调用" + i + " 回答=" + answer + ", 熔断状态=" + breaker.state()
                    + ", 主模型调用数=" + primaryCalls.get());
        }
        clock[0] = 1_000_000_000L;
        recover.set(true);
        String recovered = resilient.chat(List.of(Message.user("恢复探测")), List.of())
                .firstMessage().content();
        System.out.println("等待 1s 后探测: 回答=" + recovered + ", 状态=" + breaker.state()
                + ", 主模型调用数=" + primaryCalls.get());
    }

    private static void throttleAndCacheDemo() {
        System.out.println("\n=== 4. 限流 / 并发 / 缓存 ===");
        long[] clock = {0L};
        TokenBucketRateLimiter bucket = new TokenBucketRateLimiter(2, 1.0, () -> clock[0]);
        ConcurrencyLimiter concurrency = new ConcurrencyLimiter(2);
        ThrottledChatModel throttled = new ThrottledChatModel(
                (messages, tools) -> reply("ok"), bucket, concurrency);
        throttled.chat(List.of(Message.user("1")), List.of());
        throttled.chat(List.of(Message.user("2")), List.of());
        try {
            throttled.chat(List.of(Message.user("3")), List.of());
        } catch (ModelCallException e) {
            System.out.println("第 3 次: kind=" + e.kind() + ", message=" + e.getMessage()
                    + ", 剩余并发许可=" + concurrency.availablePermits());
        }
        clock[0] = 1_000_000_000L;
        String afterRefill = throttled.chat(List.of(Message.user("4")), List.of())
                .firstMessage().content();
        System.out.println("1s 后令牌补充: " + afterRefill
                + ", 剩余并发许可=" + concurrency.availablePermits());

        AtomicInteger calls = new AtomicInteger();
        CachingChatModel cached = new CachingChatModel((messages, tools) -> {
            calls.incrementAndGet();
            return reply("cache-" + calls.get());
        }, new InMemoryResponseCache(8, Duration.ofSeconds(30), () -> clock[0]));
        String first = cached.chat(List.of(Message.user("同样问题")), List.of())
                .firstMessage().content();
        String second = cached.chat(List.of(Message.user("同样问题")), List.of())
                .firstMessage().content();
        String third = cached.chat(List.of(Message.user("不同问题")), List.of())
                .firstMessage().content();
        System.out.println("缓存: 首次=" + first + ", 命中=" + second + ", 换问题=" + third
                + ", 实际调用=" + calls.get());
    }

    private static void routerAndCostDemo() {
        System.out.println("\n=== 5. 模型路由 + token 成本核算 ===");
        CostTracker tracker = new CostTracker();
        tracker.register(new ModelPricing("cheap-model",
                new BigDecimal("0.27"), new BigDecimal("1.10")));
        tracker.register(new ModelPricing("strong-model",
                new BigDecimal("2.00"), new BigDecimal("8.00")));
        ChatModel cheap = new CostTrackingChatModel(
                (messages, tools) -> replyWithUsage("cheap", 800, 200), "cheap-model", tracker);
        ChatModel strong = new CostTrackingChatModel(
                (messages, tools) -> replyWithUsage("strong", 1500, 600), "strong-model", tracker);
        Map<String, ChatModel> routes = new LinkedHashMap<>();
        routes.put("cheap", cheap);
        routes.put("strong", strong);
        ModelRouter router = new ModelRouter(routes,
                ModelRouter.byUserInputLength(20, "cheap", "strong"));

        String simple = router.chat(List.of(Message.user("退款政策是什么？")), List.of())
                .firstMessage().content();
        String complex = router.chat(
                        List.of(Message.user("请对比这三个订单的退款资格、时效和审批要求，并说明依据。")),
                        List.of()).firstMessage().content();
        CostTracker.Snapshot snapshot = tracker.snapshot();
        System.out.println("短问题→" + simple + "；长问题→" + complex);
        System.out.printf("账本: 请求=%d, 未计费=%d, token=%d/%d, 总成本=$%s%n",
                snapshot.requests(), snapshot.unbilledRequests(),
                snapshot.inputTokens(), snapshot.outputTokens(), snapshot.totalCostUsd());
    }

    private static ChatResponse reply(String text) {
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant(text, null), "stop")), null);
    }

    private static ChatResponse replyWithUsage(String text, int input, int output) {
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, Message.assistant(text, null), "stop")),
                new ChatResponse.Usage(input, output, input + output));
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
