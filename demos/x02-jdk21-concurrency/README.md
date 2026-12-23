# X2 · JDK 21 虚拟线程与结构化并发在 Agent 中的应用

本模块对应系列最后一篇番外 X2：在 **JDK 21** 上把 A2 工具批次执行器改为虚拟线程实现，并用 JDK 21 的 **结构化并发**（preview API）演示 Agent 工具扇出的全部成功 / 任一失败 / 竞速 / 超时取消。

## 环境（严格 JDK 21）

本机 JDK 由 **jenv** 管理；当前全局默认是 JDK 17（主线）。X2 需要 JDK 21（实测 jenv 的 `21.0.12.1`，Corretto 21.0.12.1）：

```bash
# 用 jenv 解析 JDK 21 的 JAVA_HOME，不硬编码 JDK 安装路径
export JAVA_HOME="$(JENV_VERSION=21.0.12.1 jenv javahome)"
java -version   # 应显示 21.0.12.1

cd demos
# 只跑 X2 及其依赖（agent-core）
mvn -q -o -pl x02-jdk21-concurrency -am test

# 运行离线演示（exec:exec fork 新 JVM 并带 --enable-preview）
mvn -q -o -DskipTests -pl x02-jdk21-concurrency -am package exec:exec
```

也可以在已用 `jenv local 21.0.12.1` 选好版本的目录里执行 `JAVA_HOME="$(jenv javahome)" mvn ...`。

## 为什么根聚合默认不包含 X2

- 根 `demos/pom.xml` 增加了仅 **JDK `[21,22)`** 激活的 profile `jdk21-preview`，其中才包含 `x02-jdk21-concurrency`；
- 默认 JDK 17 下根 `mvn -q -o test` 仍只跑此前的 166 个测试，不构建 X2；
- JDK 21 下根 `mvn -q -o test` 会包含 X2（实测 175 个测试全部通过）；
- JDK 25 不激活 X2：JDK 21 preview 字节码（class file 65.65535）和 `StructuredTaskScope` API 与其它 JDK 不通用，升级前要重新核对并迁移。

## 模块内容

| 类 | 说明 |
|---|---|
| `VirtualThreadToolRunner` | 基于 `Executors.newVirtualThreadPerTaskExecutor()` 的工具批次执行器：只读+幂等批次并行，混入写/非幂等/未知工具则整批串行；`Semaphore` 限制同时在途数；整批超时取消；结果按输入顺序返回 |
| `StructuredToolFanOut` | JDK 21 preview `StructuredTaskScope`：`executeAllOrNothing`（`ShutdownOnFailure`，工具 ERROR 文本视为失败）与 `firstSuccess`（`ShutdownOnSuccess`，竞速并取消慢来源）；超时/失败传播取消 |
| `Main` | 离线演示：4 个模拟 120ms 阻塞 I/O 的工具，对比串行 ~500ms 与虚拟线程 ~130ms；演示结构化全部成功与 first-success；不调用模型、不访问外网 |

## 关键 API 与 JDK 21 约束

- `StructuredTaskScope` 在 JDK 21 是 **preview API（JEP 453）**：编译需 `--release 21 --enable-preview`，运行需 `--enable-preview`；
  - Maven compiler 配 `--enable-preview`；surefire 配 `<argLine>--enable-preview</argLine>`；
  - `exec:java` 跑在 Maven JVM 内，不方便给 Maven 自身加 preview 参数，因此模块用 **`exec:exec`** fork 新 JVM（`<arguments>` 中 `--enable-preview -cp <classpath/> com.example.agent.x02.Main`）；
- `ExecutorService` 在 JDK 21 已实现 `AutoCloseable`，`close()` 会等待任务结束；若业务工具忽略中断永久阻塞，`close()` 会长时间等待——需要可中断的阻塞点与合理超时；
- 虚拟线程不是限流器：同时发起 10000 个任务仍会向 DB/HTTP 打 10000 个请求；`Semaphore` 限制在途数；
- JDK 21 中 `synchronized` 内阻塞会固定（pin）载体线程；阻塞路径优先 `ReentrantLock`/`tryLock` 或缩小同步区（后续 JDK 对 pinning 有改进，但本模块锁定 21）；
- 虚拟线程适合 I/O 等待型工具/模型调用；CPU 密集计算应使用固定平台线程池与并行度控制；
- 结构化并发规则：`fork` 只在 scope 内；必须 `join/joinUntil` 再 `throwIfFailed/result`；父线程不能提前离开 scope；`try-with-resources` 的 `close()` 会取消剩余任务并等待；
- 取消是协作式的：`Thread.sleep`、`CountDownLatch.await`、`Future.get`、可中断锁等能响应 interrupt；忽略中断的任务会让取消/关闭延迟；
- **不要**在 scope 里启动 fire-and-forget 的后台任务；不要混用平台线程池的线程局部缓存而不评估上下文传播；
- 写操作、非幂等工具一律不并行（沿用 A2 的安全并行原则）；并行前仍需工具自身参数校验、权限与限流。

## 离线测试（9 个，JDK 21）

- `VirtualThreadToolRunnerTest`（4）：
  1. `CyclicBarrier(3)` 证明 3 个只读工具在虚拟线程上并发且结果按输入顺序、线程 `isVirtual()==true`；
  2. `Semaphore(2)` 下 4 个阻塞调用峰值并发为 2（`enteredTwo` 闩锁 + 延迟 150ms 检查）；
  3. 阻塞工具超时 250ms → 结果 `ERROR: ...超时`，工具收到中断（`interrupted` 闩锁），其他结果不受影响；
  4. 批次混入 `WRITE` 工具时整批串行、调用顺序与并发峰值 1。
- `StructuredToolFanOutTest`（4）：
  1. `executeAllOrNothing` 用 `CyclicBarrier(3)` 证明并发，结果按输入顺序且线程为虚拟线程；
  2. 一个工具失败时取消兄弟并抛 `ExecutionException`（cause 含业务错误），兄弟收到中断；
  3. `firstSuccess` 返回快来源 `fast` 并取消慢来源（收到中断）；
  4. 全部工具未完成时超时 → `TimeoutException`，子任务全部被取消（中断闩锁）。
- `ConcurrencyDemoTest`（1）：`Main.run` 输出断言（`orderPreserved=true`、`*:virtual`、`structured-all`、`first-success=fast-source` 等），不断言易抖动的耗时比值。

测试全部使用闩锁/屏障验证并发、取消与保序，不使用“必须快 X 倍”的脆弱时间断言；Main 的耗时输出仅用于展示（本机实测 4×120ms 串行约 500ms、虚拟线程约 130ms）。

## 实测记录（2026-12-22）

- JDK：jenv `21.0.12.1`（Corretto 21.0.12.1）；Maven 3.9.9
- X2 单模块：`mvn -q -o -pl x02-jdk21-concurrency -am test` → 9 个测试通过
- JDK 21 根聚合：`mvn -q -o test` → 175 个测试通过（166 + X2 9）
- JDK 17 根聚合：`mvn -q -o test` → 166 个测试通过（X2 profile 不激活）
- `Main` 通过 `exec:exec` 在 JDK 21 下正常退出（退出码 0）；离线无模型/无外网
