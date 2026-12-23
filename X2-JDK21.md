# Agent 开发实战 番外 X2 · JDK 21 虚拟线程与结构化并发在 Agent 中的应用

**Agent 的工具调用，大部分时间不是在算，而是在等：等模型、等 HTTP、等数据库、等多个子任务一起回来。虚拟线程让“等”变便宜；结构化并发让“一起等、一起取消”变得可管理。**

> **系列说明**
>
> 「Java Agent 开发实战」番外 X2，也是系列最后一篇。A10 在 JDK 17 上用固定平台线程池、超时与并发限流处理稳定性；本篇切到 **JDK 21**，用虚拟线程实现工具批次并发，用结构化并发（preview API）实现工具/子任务扇出的失败取消、竞速与超时清理。
>
> **运行环境**：JDK 21（jenv 管理，实测 `21.0.12.1` / Corretto 21.0.12.1）· Maven 3.9.9 · `agent-core` 来自同仓（JDK 17 字节码，可在 21 上使用）
>
> **模型协议**：本篇离线演示不调用模型；模型/工具调用仍由 A1 的 OpenAI 兼容协议代表
>
> **示例工程**：`demos/x02-jdk21-concurrency`；GitHub 源码：[java-agent-demos / x02-jdk21-concurrency](https://github.com/kennethfan/java-agent-demos/tree/main/x02-jdk21-concurrency)
>
> **本篇目标**：理解平台线程池、虚拟线程、结构化并发三者各自解决什么；实现带只读/写分类、信号量限流、超时取消与保序的 `VirtualThreadToolRunner`；实现 `ShutdownOnFailure` / `ShutdownOnSuccess` 的工具扇出；掌握 `--enable-preview`、JVM/编译/测试/exec 配置与 jenv 多 JDK 下的工程边界；清楚 preview API 的迁移代价与生产边界。

![三种并发模型，三种代价](X2-JDK21-figs/fig1-thread-models.png)

---

## 一、开篇：Agent 的瓶颈，多数是在等

A10 的 `TimeLimitedChatModel` 已经展示了 Agent 的典型执行方式：拿一个平台线程，提交任务，`Future.get(timeout)` 等待；工具批次用固定线程池（A2 `ParallelToolExecutor`）。在 JDK 17 上，这套东西工作良好，但到高并发场景会遇到经典的矛盾：

- **线程池大小 ≈ 同时处理数**：模型调用和工具调用大部分在等网络，线程却按“等”的时间占着平台线程；为了等更多请求就要更多线程，内存与调度成本上升；
- **限流与并发混淆**：线程池既当执行器又当限流器，慢下游会占满线程，影响其他任务；
- **组合异步任务困难**：多个工具/子 Agent 一起跑时，手动写 `ExecutorService + Future + 超时 + cancel` 很容易漏取消、漏等待、让子任务逃逸；失败后兄弟任务还在后台跑，旧请求占着资源；
- **多 JDK 环境**：本机由 jenv 管理 17、21、25；A10 的示例要保住 JDK 17 基线，X2 必须只在 JDK 21 上启用，不能破坏根构建。

JDK 21 给的两个工具正好对症：

1. **虚拟线程（Virtual Threads，JEP 444，正式特性）**：由 JVM 调度的轻量线程；在可挂起的阻塞点上让出载体线程，把“一任务一线程”的编程模型带回来，特别适合 I/O 密集型工具与模型调用；
2. **结构化并发（Structured Concurrency，JEP 453，JDK 21 仍是 preview）**：用 `StructuredTaskScope` 把一组子任务的生命周期绑在一个作用域里；失败/超时传播取消，父任务必须 `join` 后才能离开，不会“fire-and-forget”。

两者不是替代关系，也不能替代 A9/A10 的权限、审批、限流与成本控制：

- 虚拟线程不是线程池，也不是限流器；每秒一万个任务就会向下游发一万个请求，仍需要 `Semaphore` / 连接池 / 令牌桶；
- 结构化并发管的是控制流与生命周期，不是权限；`try-with-resources` 能保证清理，但不能让一个忽略中断的阻塞任务瞬间停下；
- 工具并行仍遵守 A2 的副作用原则：**只读 + 幂等的批次才并行，混入写或非幂等调用整批串行**。

本篇示例在 JDK 21 下实测：4 个各阻塞 120ms 的工具，串行约 500ms，虚拟线程并发约 130ms；9 个离线测试用闩锁/屏障证明并发、限流、超时取消与保序。

---

## 二、背景与问题定义

### 2.1 三种并发模型，各自解决什么

| 模型 | 解决什么 | 不解决什么 | 适合 |
|---|---|---|---|
| 平台线程池（A2/A10） | CPU 并行；用池限制并发数 | 等待型任务的线程成本高 | CPU 密集计算、少量长任务 |
| 虚拟线程（JDK 21 JEP 444） | 高并发等待型任务，按需创建、阻塞时让出载体 | 不提升 CPU 算力、不自动限流、pinning 仍可能发生 | 工具 HTTP/DB/等待、模型调用、每请求一线程 |
| 结构化并发（JDK 21 JEP 453 preview） | 子任务分组、父作用域管理、失败/超时传播取消、统一等待 | 不是权限边界、不替代业务幂等；preview API 会变 | 多工具扇出、多子 Agent、竞速、可取消批处理 |

Agent 工程中常见的组合是：**虚拟线程做执行器 + 信号量/连接池做限流 + 结构化作用域（或等价封装）管生命周期 + A10 的超时/重试/熔断**。不要把几个机制混成一个：虚拟线程不做重试，信号量不做超时，作用域不做鉴权。

### 2.2 需求与约束

| 需求 | 实现 | 约束 |
|---|---|---|
| JDK 21 才能编译运行 | 模块 `<maven.compiler.release>21</maven.compiler.release>`；父 POM 仅在 JDK `[21,22)` profile 中包含该模块 | JDK 17 根构建不包含 X2；JDK 25 也不自动包含（preview 字节码不兼容其他 JDK 版本） |
| 预览 API | 编译与测试加 `--enable-preview`（surefire `argLine`）；Main 用 `exec:exec` fork 带参数的 JVM | `exec:java` 跑在 Maven JVM 内，不适合加 preview 参数 |
| 并发安全 | 仅当整批工具都是 `READ_ONLY` 且 `idempotent` 才并行；写入/非幂等/未知工具整批串行 | 沿用 A2 `ParallelToolExecutor` 的原则；不改变写操作的顺序语义 |
| 下游保护 | `Semaphore(maxInFlight)` 限制同时在途工具调用数 | 虚拟线程不等同限流；下游连接池与速率限制另配 |
| 超时与取消 | 并行批次共用一个 deadline；`future.cancel(true)` 中断；时间标记 ERROR；结果保序 | 取消是协作式的，忽略中断的任务会拖住 close |
| 结构化扇出 | `ShutdownOnFailure` 全部成功才返回；`ShutdownOnSuccess` 竞速；失败/超时取消兄弟 | 工具错误文本 `ERROR:` 视为失败；`ExecutionException`/`TimeoutException` 由上层分类 |
| 不破坏 JDK 17 基线 | JDK 17 根 `mvn -q -o test` 锁定 166 个测试；X2 由 JDK 21 profile 激活 | 不在 `agent-core` 中引入 JDK 21 API；X2 是独立示例模块 |

本篇不做：真实模型/网络压力测试、生产级 benchmark、JDK 24+ 的 pinning 改进迁移、JDK 25+ 的结构化并发 API 迁移、把结构化并发放进 JDK 17 主线。后续如果把系列基线升级到 JDK 21，可把 X2 的 runner 思路合并进 `agent-core` 与 A10 的模型调用层，但那是迁移项目，不是本篇承诺。

---

## 三、最小可运行工程

> **本篇源码（GitHub）**：[java-agent-demos / x02-jdk21-concurrency](https://github.com/kennethfan/java-agent-demos/tree/main/x02-jdk21-concurrency) · 共享核心：[agent-core](https://github.com/kennethfan/java-agent-demos/tree/main/agent-core)

模块 `x02-jdk21-concurrency` 依赖 `agent-core` 与 JUnit；它**只在 JDK 21 的 profile 中激活**：

![代码 1](X2-JDK21-figs/code-1.png)

父 POM 增加只在 JDK 21 生效的 profile（`[21,22)` 不含 17 与 25）：

![代码 2](X2-JDK21-figs/code-2.png)

模块 POM 固定编译器、预览参数、surefire 与 `exec:exec`：

![代码 3](X2-JDK21-figs/code-3.png)

### 3.1 虚拟线程工具批次执行器

`VirtualThreadToolRunner` 沿用 A2 的并行安全分类，用虚拟线程执行每个调用，用 `Semaphore` 限制在途，用 deadline 取消整批：

![代码 4](X2-JDK21-figs/code-4.png)

### 3.2 结构化工具扇出

`StructuredToolFanOut` 封装两个 `StructuredTaskScope` 模式；所有 `fork` 都在 `try-with-resources` 作用域内，失败/超时由 scope 取消兄弟并等待：

![代码 5](X2-JDK21-figs/code-5.png)

### 3.3 离线演示入口

![代码 6](X2-JDK21-figs/code-6.png)

在 `demos/` 下运行（先用 jenv 指定 JDK 21）：

![代码 7](X2-JDK21-figs/code-7.png)

本机实测 Main 输出：

![代码 8](X2-JDK21-figs/code-8.png)

耗时只是一次演示的观测值（不是基准）；测试不写“必须快 N 倍”的断言，而用屏障与闩锁验证并发、限流和取消行为。

---

## 四、核心机制走读

### 4.1 虚拟线程：便宜的是“等待”，不是“计算”

JDK 21 的虚拟线程把线程的调度从 OS 线程下沉到 JVM：默认载体线程池由 ForkJoinPool 提供，虚拟线程在 `sleep`、锁、队列、`Socket`/HTTP 等可挂起阻塞点上让出载体；线程栈按需增长，创建成本远低于平台线程。因此：

- **一任务一线程**：不用为了等待型任务维护一个大池，也不需要复杂的回调链；
- **不要池化虚拟线程**：`Executors.newVirtualThreadPerTaskExecutor()` 每次任务一条新虚拟线程，池化毫无收益；
- **不会提升 CPU 算力**：CPU 密集（加密、压缩、大 JSON 解析、图像处理）仍用固定平台线程池，虚拟线程多了只会争抢 CPU；
- **不是限流器**：同时 fork 10000 个工具调用就会向下游发 10000 个请求；必须用 `Semaphore`、连接池、令牌桶（A10）控制；
- **pinning 仍要关注**：JDK 21 中 `synchronized` 块内阻塞会钉住载体线程；还有 native/JNI、部分库调用；阻塞路径优先 `ReentrantLock`、`tryLock(timeout)` 或缩小同步区。后续 JDK 对 pinning 有改进，但本模块基线是 21；
- **ThreadLocal 风险**：每个虚拟线程都有自己的 thread-local；不要用它缓存大对象或跨任务传上下文；日志 MDC、追踪、审批上下文要显式传递或接入响应式上下文；
- **取消是中断**：`Future.cancel(true)` / `Thread.interrupt()` 给虚拟线程发中断；`Thread.sleep`、`CountDownLatch.await`、`Semaphore.acquire`、可中断锁会响应；忽略中断的忙等/阻塞会让取消和 `close()` 失效。

### 4.2 工具批次执行器：并发、限流、超时、保序

![工具批次的虚拟线程执行器](X2-JDK21-figs/fig2-vthread-tool-runner.png)

`VirtualThreadToolRunner.execute` 的流程：

1. **分类**：若 `calls.size() > 1` 且每个调用的工具属性都 `sideEffect == READ_ONLY && idempotent`，进入并行分支；否则（含写、非幂等、未知工具、单调用）整批串行。判断使用构造时传入的 `Map<String, ToolAttributes>`，与 A2 `ParallelToolExecutor` 相同；
2. **并行提交**：每个 `ToolCall` 提交到 `Executors.newVirtualThreadPerTaskExecutor()`；工具线程先 `Semaphore.acquire()` 再执行 `ToolRegistry.execute`，finally 释放；
3. **整批 deadline**：从提交开始计时；按输入顺序 `future.get(remaining, NANOSECONDS)`。某个 future 超时后 `cancel(true)` 所有未完成 future，后续 result 标记 `ERROR: 工具执行超时（… ms）`；已完成的结果保留；
4. **串行分支**：每个调用单独提交虚拟线程并带单个 timeout 等待；前一个超时则取消并中止后续（标记 `ERROR: 前序调用超时，批次已中止`），避免写操作在不确定状态下继续；
5. **结果保序**：返回 `List<ParallelToolExecutor.Result>`，顺序与输入一一对应，便于 tool_call_id 对齐；执行异常转成 `ERROR:` 文本，不炸掉整批（与 A2 一致）；
6. **关闭**：`close()` 调用 JDK 21 `ExecutorService.close()`（会等待任务结束）。正常批次全部 join 后关闭很快；若业务工具有忽略中断的阻塞，close 会等它，需通过可中断阻塞点与业务超时解决。

测试细节（`VirtualThreadToolRunnerTest`，4 个）：

- 3 个只读工具在 `CyclicBarrier(3)` 上会合，证明真实并发且线程 `isVirtual()==true`；结果按 `c1/c2/c3` 顺序返回；
- `Semaphore(2)` + 4 个阻塞调用：`enteredTwo` 闩锁确认 2 个进入后，再等 150ms 检查 `peak==2`，证明第 3 个没有进入；释放后 4 个全成功，峰值仍为 2；
- 250ms 超时：`fast` 成功，`hang` 得到 `ERROR: ...超时`，且挂起工具在 `CountDownLatch.await` 处收到中断（`interrupted` 闩锁）；测试用 driver 线程避免等待阻塞主线程；
- 批次混入 `WRITE` 工具（`read → write → read`）：顺序严格保持、峰值并发 1。

为什么超时用“整批 deadline”而不是每调用独立超时？对 Agent 来说，一批只读工具是为一次推理服务的：整批超过预算时，继续等剩下结果只会拖慢对话；取消并给出超时文本，让模型决定重试或降级更符合 A10 的稳定性语义。串行写批次则保留“前序失败就停”的保守策略。

### 4.3 结构化并发：作用域内生命周期与取消传播

![结构化扇出：成功、失败与竞速](X2-JDK21-figs/fig3-structured-fanout.png)

JDK 21 的 `StructuredTaskScope` 是 preview API，常用两个策略：

- `ShutdownOnFailure`：任一子任务失败就关闭作用域并取消其他子任务；`joinUntil(deadline)` 返回后调用 `throwIfFailed()`，让父线程处理 `ExecutionException`（或超时的 `TimeoutException`）；
- `ShutdownOnSuccess<T>`：第一个成功的子任务获胜，其他被取消；`joinUntil(deadline)` 后用 `result()` 取结果；全部失败/超时才异常。

`StructuredToolFanOut` 的两个入口：

1. `executeAllOrNothing(registry, calls, timeout)`：把每个 `ToolCall` 包装成 `Callable<String>` 在 `ShutdownOnFailure` 中 `fork`；工具执行返回文本，若以 `"ERROR:"` 开头则抛出 `IllegalStateException` 触发失败关闭；`joinUntil(Instant.now().plus(timeout))` → `throwIfFailed()` → 按 forked 顺序 `subtask.get()` 组装结果。任何工具失败或批次超时都会取消仍在运行的兄弟；
2. `firstSuccess(tasks, timeout)`：使用 `ShutdownOnSuccess<T>`；每个来源 `fork`；`joinUntil` 后 `result()` 返回第一个成功结果；其余来源由 `close()` 取消。适用于多数据源/多模型提供者竞速。

测试细节（`StructuredToolFanOutTest`，4 个）：

- `ShutdownOnFailure` 中 3 个工具用 `CyclicBarrier(3)` 并发会合并返回 `v1:true, v2:true, v3:true`（虚拟线程且有序）；
- 失败取消：`slow` 启动后 sleep 5s，`failing` 等它启动后抛 `boom`；结果抛 `ExecutionException` 且 cause 含 `boom`，`slow` 收到中断（`slowInterrupted` 闩锁）；
- 竞速：`slow` 启动后 sleep 5s，`fast` 等它启动后立即返回 `fast`；`firstSuccess` 返回 `fast` 并中断 `slow`；
- 超时：两个 sleep 工具 300ms 未完成，`joinUntil` 抛 `TimeoutException`，两个子任务均收到中断（`interrupted` 计数 2）。

关键规则与边界：

- **不能 fire-and-forget**：`fork` 只属于当前作用域；父线程必须在 `try-with-resources` 结束前 `join/joinUntil`；`close()` 会取消未完成子任务并等待；不能在作用域外持有 `Subtask` 继续用；
- **失败不是异常吞掉**：`ShutdownOnFailure` 需要 `throwIfFailed()` 才会以 `ExecutionException` 抛出首个失败；`ShutdownOnSuccess` 需要 `result()` 才返回或抛异常；漏掉这两步会得到静默结果；
- **超时先 `joinUntil` 再处理**：`joinUntil` 抛 `TimeoutException` 后 `try-with-resources` 关闭作用域、取消子任务；不要忽略超时继续读取 subtask；
- **取消是协作式的**：子任务必须在可中断的阻塞点上；若工具内部 `synchronized` 长时间阻塞或忽略中断，取消会延迟，`close()` 也会等——用 `ReentrantLock` / 可中断 I/O / 业务超时；
- **错误语义**：`ToolRegistry.execute` 把工具异常转为 `"ERROR:"` 文本；`executeAllOrNothing` 必须显式将其视为失败，否则会把工具错误当成功返回；如果业务需要部分成功汇总，改用 `ShutdownOnFailure` 手动收集或普通 `VirtualThreadToolRunner`，不要误用“全有或全无”；
- **preview 的代价**：JDK 21 下编译、测试、运行都要 `--enable-preview`；class file 标记为 preview（65.65535），不能在其他 JDK 上加载；升级到后续 JDK 时要重查 API（例如构造/配置方式有调整）并迁移，不能直接换 `JAVA_HOME` 就跑；
- **与虚拟线程的关系**：结构化作用域默认使用虚拟线程执行子任务，因此适合 I/O 等待；CPU 密集子任务仍应交给固定平台池，或限制并发。

### 4.4 和 A10 的稳定性机制如何配合

- A10 的 `TimeLimitedChatModel` 负责单次模型调用超时（`Future.get(timeout)` + cancel）；A10 的 `RetryingChatModel` 负责重试；`CircuitBreaker`/降级/限流各司其职；
- X2 的 `VirtualThreadToolRunner` 负责工具批次：只读并发、限流、整批超时；
- 不要把“整批超时”与“单次重试”叠加成不可预期的等待：如果 `RetryingChatModel` 内部每次尝试都新建作用域且总 deadline 不清，重试会把总时长拉长；应该把**总预算**放在外层，内层每次尝试只拿剩余预算；
- `StructuredToolFanOut` 的失败取消不会自动重试；是否重试由 Agent 层按错误类型（超时/限流/业务错误）与 A10 策略决定；
- `ThreadLocal`/MDC/追踪上下文不会因为虚拟线程自动变成正确的分布式追踪；需要显式传 traceId/requestId 或使用框架上下文，避免把日志/审计信息绑定在错误的线程本地；
- 写操作、审批与审计仍按 A9/A12：并发只对只读、幂等有效；写工具串行并保证幂等键/审批。

### 4.5 多 JDK 与 jenv 的工程边界

- 本机 jenv 管理多个 JDK（17 主线、21、25 等）。默认 shell 的 `java` 是 jenv shim（当前 17.0.7）；X2 用 `JENV_VERSION=21.0.12.1` 解析 JDK 21 的 `JAVA_HOME`，不写死 `/Library/Java/...` 路径；
- 父 POM 用 `<activation><jdk>[21,22)</jdk></activation>` 只在 21 上包含 X2；JDK 17 下根 `mvn -q -o test` 仍只跑 166 个测试、不碰 preview；
- JDK 21 下根 `mvn -q -o test` 会构建 X2：实测 175 个测试全部通过（166 + X2 9）；A11 六个框架实验室 6 个测试单独验证，全量合计 181（其中部分实验室在 JDK 21 上也可运行，但按各篇锁定环境为准）；
- JDK 25 不激活 X2：不要以为“版本越高越兼容”；preview 类文件/API 不兼容，需要单独迁移验证；
- Maven `exec:exec` 的坑：聚合父 POM 调用 `exec:exec` 时先校验 `executable`，即使 `skip=true` 也可能报 `The parameter 'executable' is missing`；父 POM 配一个占位 `${java.home}/bin/java` 可让 skip 生效；模块自身用 `<classpath/>` 元素而不是 `%classpath` 字符串，确保 fork 的 classpath 正确；
- 测试中 JDK 是 Surefire fork 的 `java`（Maven 运行的 JDK 21），X2 所有测试已加 `--enable-preview`。

### 4.6 离线测试

X2 新增 9 个离线测试（JDK 21）：

- `VirtualThreadToolRunnerTest`（4）：并发+虚拟线程+保序；`Semaphore` 峰值 2；超时取消与中断；写操作整批串行；
- `StructuredToolFanOutTest`（4）：`ShutdownOnFailure` 并发+有序；失败取消兄弟；`ShutdownOnSuccess` 竞速取消慢来源；超时取消全部子任务；
- `ConcurrencyDemoTest`（1）：`Main.run` 输出（串行/虚拟/保序/结构化/竞速），不断言耗时比值。

测试全部离线（无网络、无模型、无外部服务），JDK 21 单模块运行约 2 秒；根聚合 JDK 17 下 X2 不激活，保持 166 个测试；JDK 21 下根聚合 175 个测试通过。

---

## 五、工程化与踩坑（Java 视角）

### 5.1 虚拟线程

- 不要池化虚拟线程：直接用 `Executors.newVirtualThreadPerTaskExecutor()` / `Thread.ofVirtual()`；池化只会增加排队与复杂度；
- 不要用虚拟线程跑长时间 CPU 密集任务：CPU 密集型用固定大小平台线程池（`Runtime.availableProcessors()` 或任务指定的并行度）；
- 限流必须独立：连接池、`Semaphore`、令牌桶（A10）；虚拟线程只负责承载等待；
- 避免 `synchronized` 包围阻塞 I/O；改用 `ReentrantLock`、`tryLock(timeout)`、缩小同步块；注意第三方库内部锁与 native 调用；
- 不要依赖 `ThreadLocal`/MDC 自动跨任务传递；显式传 requestId/traceId 或在框架层接入上下文传播；
- 每个任务都有完整栈，但栈是按需增长的；不要让业务对象被长生命周期缓存持有引用；
- 虚拟线程异常同样走未捕获异常处理器/JUnit；不要用 `Thread.stop` 或忙等轮询取消；用中断与协作取消；
- 用信号量/队列做背压，不要无限 `submit` 到手写队列；`ExecutorService.close()` 在 JDK 21 等待所有任务结束，应用关闭时通常先 `shutdown` + 超时再 `shutdownNow`。

### 5.2 结构化并发（JDK 21 preview）

- 编译与运行都必须 `--enable-preview`，并且用同一个 JDK 版本（21）；`--release 21` 与 `--enable-preview` 组合下 class 65.65535 只能被 21+preview 运行；
- 不要把 `StructuredTaskScope` 作为外部 API 的入参/返回值泄漏；作用域是局部生命周期对象；
- `fork` 的 Callable 不要阻塞在父线程持有的锁/资源上，否则“取消兄弟”也可能卡住；在 scope 外准备只读数据更安全；
- `join()`/`joinUntil()` 前不要 `get()` 子任务；`get()` 在未 join 前可能抛 `IllegalStateException`（API 约束）；按“fork → joinUntil → throwIfFailed/result → 读取”顺序使用；
- 只读/幂等工具才进入 `executeAllOrNothing` 并行扇出；写工具若需要“全部成功或全撤销”，那是事务/补偿问题（A12 补丁事务），不是结构化并发自动带来的；
- 超时异常（`TimeoutException`）与执行异常（`ExecutionException`）分类映射到 Agent 的错误处理/重试策略，不要把 `ExecutionException` 原样吐给模型；
- 预览 API 的迁移成本真实存在：JDK 21 到后续 JDK 的 API 有调整，生产采用前评估“锁定 JDK 21 + preview”的维护成本；虚拟线程本身是正式特性可用，结构化并发可以先在实验/非关键路径验证；
- 如果团队不能接受 preview，可用 `ExecutorService.invokeAll` + 超时 + 手动取消作为等价但更啰嗦的替代；代价是漏等待/漏取消风险更高。

### 5.3 工具并发语义

- 只读+幂等才能并行：不要因为“虚拟线程便宜”就把写工具并发；A2 的 `ToolAttributes` 分类仍生效；
- 限流符合同一“资源池”语义：不同下游（DB、第三方 API、内部服务）最好用不同信号量/连接池，避免一个慢下游拖垮全部；
- 超时后不要把部分成功当整体成功：并行批次里已完成的只读结果可保留，但调用方必须知道哪些是 `ERROR`；结构化 `executeAllOrNothing` 则全部失败取消返回异常；
- 结果保序：`tool_call_id` 与输入顺序对齐是 Agent 正确性的前提之一，不能按完成顺序返回；
- 写工具串行 + 超时中止整个批次，避免前序写超时后继续执行后续写；可结合幂等键处理重试；
- 取消后释放许可：`finally` 中释放信号量；被取消但未启动的任务不会获取许可，避免泄漏；
- 不要在工具里再次创建无限嵌套虚拟线程/信号量；嵌套限流容易死锁（父持有许可等子任务）；需要分层 limit 并设置独立池。

### 5.4 常见坑速查

| 坑 | 现象 | 解法 |
|---|---|---|
| 虚拟线程当线程池 | 池化后排队/资源浪费 | 每任务一虚拟线程；需要并发上限用 Semaphore |
| 虚拟线程当限流器 | 下游被打满 | 连接池/信号量/令牌桶做背压 |
| CPU 任务塞进虚拟线程 | 吞吐不升反降 | CPU 密集用固定平台池 |
| JDK 21 pinning | 高并发下载体线程被占、吞吐下降 | 避免 synchronized 内阻塞；用 ReentrantLock/可中断 I/O |
| 忘记 `--enable-preview` | 编译报 preview 需启用，或运行 UnsupportedClassVersionError | 编译/测试/exec 全链路加参数；JDK 21 专属 profile/module |
| 跨 JDK 复用 preview 字节码 | JDK 17/25 直接加载失败 | 锁定 JDK 21 或升级时迁移核对；根构建按 jdk 版本激活 |
| scope 外 `fork` 或提前返回 | 子任务逃逸/IllegalStateException | fork 只在 try-with-resources 内；join 后才离开 |
| `throwIfFailed` 漏调 | 子任务失败被静默忽略 | ShutdownOnFailure 必须 joinUntil/join + throwIfFailed |
| `firstSuccess` 漏 `result` | 竞速结果丢失 | joinUntil 后调用 result；捕获 Timeout/Execution |
| 取消不生效 | 超时/关闭一直等 | 子任务使用可中断阻塞；忽略中断的库调用需隔离/超时 |
| `close()` 等挂起任务 | 应用停不下来 | 设业务超时+可中断；关闭前 shutdown 并监控 |
| 写工具混入并行 | 执行顺序乱、竞态 | 保持 A2 只读+幂等分类；写批次串行 |
| 用 `%classpath` 在 exec:exec | 找不到主类 | 用 `<classpath/>` 元素；参数放 `<argument>` |
| 父 POM exec:exec 报 executable 缺失 | skip 也先校验参数 | 父 POM 配占位 `<executable>${java.home}/bin/java</executable>` |
| 用错 JDK/JAVA_HOME | Maven 用 17 编译 21 代码 | `JAVA_HOME="$(JENV_VERSION=21.0.12.1 jenv javahome)"`；确认 `mvn -version` |

---

## 六、设计取舍与横向对比

| 选择 | 优点 | 代价 | 建议 |
|---|---|---|---|
| 保留平台线程池（A10 现状） | 兼容 JDK 17，成熟稳定 | 等待型任务线程成本高、调大池增加资源 | JDK 17 基线继续用；I/O 密集且已升级 21 再迁移 |
| 虚拟线程执行器 | 一任务一线程、阻塞时让出载体、代码直观 | preview 无关但 pinning/限流/上下文仍需设计；需 JDK 21 | JDK 21 上的 I/O 工具与模型调用优先考虑 |
| 结构化并发（JDK 21 preview） | 范围清晰、失败/超时自动取消、避免孤儿任务 | preview API、需 `--enable-preview`、跨 JDK 升级成本 | 新项目/内部工具评估采用；生产关键路径等待最终 API 或做封装隔离 |
| `CompletableFuture` 手动组合 | 无 preview 门槛、生态熟悉 | 漏取消/漏等待/异常传播靠人；作用域不封闭 | 简单单任务或已用响应式框架时；扇出用封装好的工具 |
| `ExecutorService.invokeAll` | 标准 API、可超时 | 超时后需手动 cancel/等待；不自动失败关闭；嵌套难 | 不采用 preview 时的折中；用统一 runner 封装 |
| 全有或全无扇出 | 数据一致性好、失败响应清晰 | 一部分成功也全部丢弃；可能浪费 | 多源查询/读任务；写事务用 A12 事务/补偿 |
| 竞速 first-success | 降低多源尾部延迟、多模型兜底 | 取消慢来源的浪费；需确保幂等；失败分类复杂 | 只读多源/多模型兜底；不要对写操作竞速 |
| 虚拟线程 + Semaphore | 并发廉价 + 下游保护 | 需调参与观测；信号量公平性/释放细节 | 生产默认组合；不同下游独立限额 |
| 线程池大小当限流 | 一处配置简单 | 等待占满池影响其他任务；难按下游拆分 | 升级 21 后拆分执行器与限流器 |

判断原则：

1. **先分清 CPU 与等待**：CPU 密集继续平台池；等待型 I/O 才是虚拟线程的主场；
2. **并发 ≠ 无限**：虚拟线程降低线程成本，但连接、CPU、下游配额仍需要限流与背压；
3. **扇出要有边界**：用作用域封装子任务生命周期；失败/超时取消；不要把任务丢到后台不等待；
4. **preview 是工程决策**：JDK 21 上虚拟线程稳定可用；结构化并发评估采用收益与升级成本，必要时用标准库等价封装；
5. **保住系列基线**：JDK 17 主线示例不被 X2 破坏；通过 jenv + Maven JDK profile 让 17/21 各自正确构建。

---

## 七、动手练习与评估

### 练习 1：把 A2 `ParallelToolExecutor` 迁移到虚拟线程

在 JDK 21 profile 下复制/新增 `VirtualParallelToolExecutor`，让 A2 的批次执行器也可选虚拟线程；保留 JDK 17 兼容实现；用 `CyclicBarrier` 与 `Semaphore` 测试并发/保序/限流，并对比平台线程池在 1000 个 200ms 阻塞任务下的线程数与延迟（压测时注意限制下游，不要打真实服务）。

### 练习 2：按下游拆分限流

给 `VirtualThreadToolRunner` 增加按工具/下游分组的 `Semaphore`（例如 `db` 2、`http` 8），不同下游互不阻塞；测试两个下游同时运行、各自不超过配额；思考如何避免嵌套调用的信号量死锁。

### 练习 3：把结构化扇出接入 Agent 工具循环

在 `GuardedAgent`/Coding Agent 的只读工具批次中接入 `StructuredToolFanOut.executeAllOrNothing`（或按业务选择 `VirtualThreadToolRunner`）；把 `TimeoutException`/`ExecutionException` 映射为模型可理解的错误文本，保留原 `tool_call_id` 顺序；测试一次工具失败后其他订阅/搜索工具被取消且审计只记录实际执行者。

### 练习 4：处理“不响应中断”的工具

写一个忽略中断、阻塞 5 秒的工具，用 `StructuredToolFanOut` 与 `VirtualThreadToolRunner` 分别跑；观察超时后子任务是否仍运行、`close()` 是否等待；为它设计隔离（独立执行器/不进入关键批次/降低最大等待）并在 README 记录结论。

### 练习 5：对比 CPU 密集任务

实现一个 CPU 密集工具（如大量 BigDecimal/SHA-256 计算），分别在虚拟线程与固定平台线程池上并发 8 个；测量吞吐与延迟，验证“虚拟线程不提升 CPU 算力”；记录 CPU 核心数、线程数与指标。

### 练习 6：稳定性与上下文传播

把 A10 的 `TimeLimitedChatModel`/重试策略与 X2 结合：给一次模型调用外层总预算，内层工具扇出只拿剩余 deadline；在结构化子任务中显式传递 traceId/租户上下文与 meter 指标，验证取消/超时不会泄漏 span 或许可；检查 `MeterRegistry` 中 in-flight 与 timeout 计数。

### 练习 7：jenv 多版本切换与根构建

用 `jenv versions` 确认 17/21/25；分别在 JDK 17（根测试不包含 X2）与 JDK 21（包含 X2）运行 `mvn -q -o test`，记录测试数；用 JDK 25 尝试构建 X2 验证 profile 不激活，并说明若要把 X2 迁移到 25 需要修改哪些编译/运行参数与 API（只分析，不在 25 上强行运行 preview 类）。

### 验收清单

- [ ] 用 jenv 切到 JDK 21（`JAVA_HOME="$(JENV_VERSION=21.0.12.1 jenv javahome)"`），`mvn -version` 显示 21
- [ ] X2 单模块 `mvn -q -o -pl x02-jdk21-concurrency -am test` 通过（9 个测试）
- [ ] JDK 17 根聚合 `mvn -q -o test` 仍通过且不激活 X2（166 个测试）
- [ ] JDK 21 根聚合 `mvn -q -o test` 通过（175 个测试）
- [ ] `exec:exec` 演示正常：`orderPreserved=true`、`*:virtual`、`structured-all`、`first-success=fast-source`
- [ ] 测试证明：只读并行、写串行、信号量峰值、超时取消、失败/超时取消兄弟、firstSuccess 取消慢来源、结果保序
- [ ] 理解 JDK 21 structured concurrency 是 preview，编译/运行需 `--enable-preview`；没有把 X2 引入 JDK 17 基线
- [ ] 能说明虚拟线程 ≠ 限流器、≠ CPU 加速；pinning、协作取消、close 等待、上下文传播风险清楚

### 评估思路

- **并发正确性**：并发批次/限流峰值/取消中断/保序测试通过；写操作不并行；无泄漏许可/线程；
- **性能与资源**：相同阻塞时间下吞吐、P95/P99 延迟、平台线程数/内存；与固定池对比；不要只报单次耗时；
- **稳定性**：超时/取消后资源释放；不响应中断的工具有无隔离；close/停机是否在预算内；监控 in-flight 与超时率；
- **升级成本**：在 JDK 21 锁定 preview 的运行/CI 成本；升级到 25+ 的迁移清单与回归测试。

---

## 八、写在最后：系列收官

X2 是「Java Agent 开发实战」最后一篇。到这里，13 篇正篇 + 2 篇番外全部完成：

- **A1–A6** 打地基：Agent 循环、Function Calling 工具系统、上下文与记忆、RAG、规划反思、工作流与人工暂停；
- **A7、A11、A13** 扩视野：多 Agent 协作、框架选型与迁移、协议前沿与评估基准；
- **A8–A10** 保质量：评测与可观测、安全护栏、成本性能与稳定性；
- **A12** 做综合：用 Java 写一个可审批、可回滚、可评测的 Coding Agent；
- **X1、X2** 补深水区：MCP 服务端（stdio + Streamable HTTP）与 JDK 21 虚拟线程/结构化并发。

Java 在 Agent 工程里的价值，从来不是“调一个模型 API”，而是把**类型与工具契约、并发与超时、权限与审批、可观测与评测、回滚与成本**这些后端基本功，放进一个会自主行动的循环里。X2 用虚拟线程和结构化并发结束这个系列，也是想强调最后一点：

> 让 Agent 更快地做更多事之前，先让每一次“等待、取消、失败与关闭”都有边界、有人等、收得住。

后续如果继续更新，可以在已完成的工程上按需扩展：JDK 21 基线迁移、MCP 客户端接入 Coding Agent、Computer Use 实验环境、多 Agent 评估集等。系列总纲与所有示例都在下方。

> 参考：[JEP 444: Virtual Threads](https://openjdk.org/jeps/444) · [JEP 453: Structured Concurrency (Preview)](https://openjdk.org/jeps/453)
>
> 系列总纲：[`00-系列总纲.md`](./00-系列总纲.md)
