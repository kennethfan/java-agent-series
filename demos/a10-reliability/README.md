# A10 · 成本、性能与稳定性

本模块对应系列第 10 篇，演示**不依赖 LLM Key** 的 Agent 可靠性组件与离线演示：

- **流式（SSE）**
  - `SseParser`：按空行分事件、多行 `data:` 拼接、注释/事件名、CRLF、EOF 兜底
  - `OpenAiCompatibleStreamingClient`：增量回调文本；聚合 `tool_calls` 分片；HTTP/网络/超时/解析错误分成 `ModelCallException`
  - `ModelCallException`：`TIMEOUT / NETWORK / RATE_LIMITED / SERVER_ERROR / AUTH_ERROR / CLIENT_ERROR / INVALID_RESPONSE / CIRCUIT_OPEN`，判断是否可重试；`OpenAiCompatibleClient` 也已接入分类
- **超时 / 重试 / 熔断 / 降级**
  - `TimeLimitedChatModel`：独立线程执行 + `Future.get(timeout)`，超时取消并抛 `TIMEOUT`
  - `RetryPolicy` + `RetryingChatModel`：只重试可重试分类，指数退避有上限，可注入 `Sleeper`
  - `CircuitBreaker` + `CircuitBreakingChatModel`：CLOSED / OPEN / HALF_OPEN 三态，半开只允许一个探测
  - `FallbackChatModel`：主模型可用性故障（可重试错误/熔断打开）切备用；鉴权/参数错误不降级
- **限流与并发**
  - `TokenBucketRateLimiter`（可注入时钟）、`ConcurrencyLimiter`（Semaphore）、`ThrottledChatModel`（并发许可在 finally 释放）
- **缓存**
  - `CachingChatModel`（messages+tools 的 SHA-256 键，可替换 `ResponseCache`）
  - `InMemoryResponseCache`（LRU + TTL，线程安全；多实例需外部缓存与键命名空间）
- **模型路由**
  - `ModelRouter` + `RouteSelector`；示例提供 `byUserInputLength`（仅演示，生产应以评测/任务分类为依据）
- **成本核算**
  - `ModelPricing`（USD/百万 token，BigDecimal，8 位小数 HALF_UP）
  - `CostTracker`（实际 usage 成本 + 未计费请求计数，不把估算混入账单）
  - `CostTrackingChatModel`（usage 缺失记为 unbilled，非法 usage 抛 `INVALID_RESPONSE`）

## 运行（无需 Key）

在仓库根目录执行：

```bash
mvn -q -DskipTests -pl a10-reliability -am package exec:java
```

`Main` 在本地回环地址启动一个 `HttpServer` 模拟 SSE 响应，其余各段使用注入时钟/脚本模型，不访问外网；输出依次演示：

1. SSE 增量回调 + 累计结果（本地 HTTP）
2. 超时 + 重试（第 3 次成功，打印退避）与慢调用超时
3. 熔断 + 降级（主模型连续失败 → 切备用；等待后半开探测恢复）
4. 令牌桶限流/并发释放与响应缓存命中
5. 模型路由 + token 成本账本

## 离线测试

在仓库根目录执行：

```bash
mvn -q -o test
```

A10 相关测试（agent-core 18 个 + a10 1 个）：

- `SseParserTest`：多行 data、注释、event、CRLF、无末尾空行、空输入
- `OpenAiCompatibleStreamingClientTest`：本地 HTTP 流式内容/工具调用分片聚合、请求体 `stream=true`、429/401 分类
- `TimeLimitedChatModelTest`：超时、正常返回、异常透传
- `RetryingChatModelTest`：重试成功与退避序列、非可重试快速失败、最大次数、睡眠中断恢复中断标记
- `CircuitBreakerTest`：达到阈值打开、打开期拒绝、等待后半开、成功关闭、半开失败重开
- `FallbackChatModelTest`：可重试错误降级、鉴权错误不降级、熔断打开触发降级
- `ThrottledChatModelTest`：令牌桶补充、并发满快速失败、异常释放许可
- `CachingChatModelTest`：缓存命中、不同问题未命中、LRU 容量、TTL 过期
- `ModelRouterTest`：按输入长度路由、未知路由 `CLIENT_ERROR`
- `CostTrackerTest`：BigDecimal 成本、实际/未计费统计、未注册模型、负 usage、非法响应
- `ReliabilityDemoTest`：`Main` 离线演示完整跑通

## 注意

- `TimeLimitedChatModel` 的超时只取消本地等待并中断线程，不能保证远端停止生成/计费；流式响应一旦开始输出，不要整体重试，否则会重复拼接。
- 重试只用于幂等/只读请求；工具调用/有副作用请求需要幂等键与审批（A9），不要盲目重试。
- 熔断器统计所有异常，生产建议区分可重试错误与客户端/鉴权错误，避免配置错误把正常流量熔断。
- 缓存实例必须按模型、提示词版本、租户/用户隔离；不要在缓存键里遗漏工具定义/上下文；有副作用或强时效的调用不要缓存。
- 限流是单进程实现；多实例部署需要集中式限流/排队，并与下游模型的 RPM/TPM 配额对齐。
- 成本账本只记录响应中真实 usage；缺少 usage 记 `unbilledRequests`，不要用估算值混入账单；单价从配置读取。
- 示例不包含真实并发/压力测试与 P95/P99 指标，生产需接入指标、告警与压测（A8）。
