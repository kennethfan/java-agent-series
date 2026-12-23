# Agent 开发实战 ⑦/13 · 多 Agent 系统：分工、协作与代价

**多 Agent 不是“多开几个模型就更聪明”。真正的难点是边界：谁负责什么、消息怎么传、失败如何传播、多花的调用值不值。**

> **系列说明**
>
> 「Java Agent 开发实战」第 7 篇（共 13 篇，扩展篇）。A1–A6 讲的是单个 Agent 的循环、工具、上下文、检索、规划与工作流；本篇讨论多个 Agent 如何分工协作，以及它带来的成本与调试复杂度。
>
> **代码基线**：JDK 17（本地 17.0.7）· Maven 3.9.9 · Jackson 2.19.2 · JUnit 5.9.3
>
> **模型协议**：OpenAI 兼容 Chat Completions，默认 DeepSeek（`https://api.deepseek.com` / `deepseek-chat`）
>
> **示例工程**：`demos/a07-multi-agent`，共享核心在 `demos/agent-core`；GitHub 源码：[java-agent-demos / a07-multi-agent](https://github.com/kennethfan/java-agent-demos/tree/main/a07-multi-agent)
>
> **本篇目标**：实现一套进程内的多 Agent 协议与 Supervisor（角色卡片、消息信封、委派/交接、白名单、轨迹与失败传播），并用模型驱动的主管与三个客服角色演示一次完整协作；同时理解 A2A 的边界与代价。

![多 Agent 协作拓扑](07-多Agent-figs/fig1-multi-agent-topology.png)

---

## 一、开篇：一个 Agent 不够用了吗？

考虑一个售后退款请求：“订单 ORD-1001，金额 880 元，支付后 3 天，已发货，有凭证，能退款吗？”

一个 Agent 当然可以完成：查订单、判断政策、给结论。但实际业务里，这几个动作经常被拆给不同角色：

- **订单核对员**只报告订单事实，不碰审批；
- **退款初审员**按政策判断，遇到高风险申请要转给更专业的角色；
- **退款复核专员**处理高金额/已发货的例外，给最终结论；
- **主管**决定先找谁、根据结果再找谁，最后汇总回答用户。

拆成多 Agent 的诱因是：每个角色可以有自己的提示词、工具、权限、甚至独立的模型与知识库；复杂任务看起来更容易分工。

但多 Agent 的代价也真实存在：

- 每多一次委派、交接，就多一次模型调用、延迟和 token 成本；
- 上下文容易失控：把完整历史群发给所有 Agent，成本和泄露风险都会上升；
- 失败传播变复杂：一个 Worker 超时，主管是重试、换人还是告诉用户失败？
- 交接可能循环：A 交给 B，B 又交回 A；
- 没有轨迹就无法调试：为什么最后会走到这个 Agent？谁说了什么？

这一篇的目标不是证明“多 Agent 更高级”，而是把协作机制写清楚、把边界固定住，再用轨迹与预算看清楚它的代价。

---

## 二、背景与问题定义：多 Agent 的三种拓扑

| 拓扑 | 谁决定下一步 | 通信方式 | 优点 | 风险 |
|---|---|---|---|---|
| Supervisor（主管） | 主管逐轮决定委派谁或结束 | Worker 只向主管回报结果 | 可控、易审计、职责清晰 | 主管可能成为瓶颈；轮次成本高 |
| Handoff（交接） | Worker 直接把任务交给另一个 Worker | 点对点消息 | 路径短、专业间转交自然 | 容易循环、越权交接、上下文丢失 |
| Peer / 群体讨论 | 多个 Agent 平级互发消息 | 群聊/黑板 | 能多角度讨论 | 成本高、易跑题、难收敛 |

A7 的实现是 **Supervisor + 受控 Handoff 的混合**：

1. 主管从“角色卡片”中选择 Worker，发送一条明确的委派消息；
2. Worker 只看到发给自己的消息，不接触其他 Agent 的私有上下文；
3. Worker 可以返回“完成”“失败”或“请求交接给某个 Agent”；
4. 交接必须经过 `HandoffPolicy` 白名单，并受循环检测与总调用上限约束；
5. 所有委派、交接、成功、失败和最终回答写入 `TraceEvent` 轨迹；
6. 任何失败都立即以 `FAILED` 返回，保留原因，不编造最终答案。

### 2.1 A2A 协议放在什么位置？

A2A（Agent2Agent）面向的是**跨进程、跨团队、跨组织**的 Agent 互操作：Agent 通过 Agent Card 暴露能力，通过 Task/Message/Artifact 描述协作，用 JSON-RPC/HTTP 或流式通道通信，并需要认证授权、版本协商、任务状态与幂等。

A7 不实现完整 A2A，但概念可以一一映射：

| 本地教学模型 | A2A / 生产对应 |
|---|---|
| `AgentCard` | Agent Card：身份、能力、技能、端点 |
| `AgentMessage` | Message/Task 指令：taskId、发送方、内容、类型 |
| `WorkerResult` | Task 状态（completed/failed）与 Artifact/输出 |
| `TraceEvent` | 可观测性/审计事件（需补充时间、耗时、用量） |
| `HandoffPolicy` | 租户/角色/权限策略与授权白名单 |
| `maxSteps` | 任务级预算与超时 |

进程内直接调用适合先把协议和失败语义讲清楚；一旦跨进程，就必须补上身份认证、网络错误、重试幂等、数据脱敏、版本兼容与审计，这些在 A9/A10/A13 继续展开。

---

## 三、最小可运行工程

> **本篇源码（GitHub）**：[java-agent-demos / a07-multi-agent](https://github.com/kennethfan/java-agent-demos/tree/main/a07-multi-agent) · 共享核心：[agent-core](https://github.com/kennethfan/java-agent-demos/tree/main/agent-core)

A7 在 `agent-core` 新增 `multi` 包，并增加 `a07-multi-agent` 模块：

```text
demos/
├── agent-core/src/main/java/com/example/agent/core/multi/
│   ├── AgentCard.java
│   ├── AgentMessage.java
│   ├── WorkerAgent.java
│   ├── WorkerResult.java
│   ├── TraceEvent.java
│   ├── RoutingDecision.java
│   ├── SupervisorRouter.java
│   ├── HandoffPolicy.java
│   ├── SupervisorResult.java
│   ├── SupervisorAgent.java
│   ├── JsonOutput.java
│   ├── LlmSupervisorRouter.java
│   └── LlmRoleWorker.java
└── a07-multi-agent/src/main/java/com/example/agent/a07/
    ├── SupportTeam.java
    └── Main.java
```

父 POM 增加模块：

```xml
<modules>
  <module>agent-core</module>
  <module>a01-minimal-agent</module>
  <module>a02-tool-system</module>
  <module>a03-context-memory</module>
  <module>a04-rag</module>
  <module>a05-plan-reflect</module>
  <module>a06-workflow</module>
  <module>a07-multi-agent</module>
</modules>
```

`a07-multi-agent` 的 POM 与 A1 相同，入口类换成 `a07.Main`：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
  <modelVersion>4.0.0</modelVersion>

  <parent>
    <groupId>com.example.agent</groupId>
    <artifactId>agent-demos</artifactId>
    <version>0.1.0-SNAPSHOT</version>
  </parent>

  <artifactId>a07-multi-agent</artifactId>
  <name>a07-multi-agent</name>

  <dependencies>
    <dependency>
      <groupId>com.example.agent</groupId>
      <artifactId>agent-core</artifactId>
    </dependency>
    <dependency>
      <groupId>org.junit.jupiter</groupId>
      <artifactId>junit-jupiter</artifactId>
      <scope>test</scope>
    </dependency>
  </dependencies>

  <build>
    <plugins>
      <plugin>
        <groupId>org.codehaus.mojo</groupId>
        <artifactId>exec-maven-plugin</artifactId>
        <configuration>
          <skip>false</skip>
          <mainClass>com.example.agent.a07.Main</mainClass>
        </configuration>
      </plugin>
    </plugins>
  </build>
</project>
```

### 3.1 角色、消息与结果契约

角色对外只暴露能力卡片，不暴露私有提示词：

```java
package com.example.agent.core.multi;

import java.util.List;

/**
 * Agent 卡片：对外暴露身份、能力说明与技能标签，用于发现与路由。
 * 不包含模型的私有系统提示词、工具实现等内部细节。
 */
public record AgentCard(String id, String name, String description, List<String> skills) {

    public AgentCard {
        requireText(id, "id");
        requireText(name, "name");
        requireText(description, "description");
        if (skills == null) {
            throw new IllegalArgumentException("skills 不能为 null");
        }
        for (String skill : skills) {
            requireText(skill, "skill");
        }
        skills = List.copyOf(skills);
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
```

消息信封固定了发送方、接收方、类型、任务关联 id 与内容：

```java
package com.example.agent.core.multi;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Agent 之间的消息信封：明确发送方、接收方、消息类型、任务关联 id、内容与附加属性。
 * 使用 taskId 关联同一次协作，messageId 便于追踪与幂等去重。
 */
public record AgentMessage(String id, String from, String to, Type type,
                           String taskId, String content, Map<String, String> attributes) {

    public enum Type {
        DELEGATE, HANDOFF, RESULT, ERROR
    }

    public AgentMessage {
        requireText(id, "id");
        requireText(from, "from");
        requireText(to, "to");
        if (type == null) {
            throw new IllegalArgumentException("type 不能为空");
        }
        requireText(taskId, "taskId");
        requireText(content, "content");
        Map<String, String> copy = new LinkedHashMap<>();
        if (attributes != null) {
            for (Map.Entry<String, String> entry : attributes.entrySet()) {
                requireText(entry.getKey(), "attributes key");
                if (entry.getValue() == null) {
                    throw new IllegalArgumentException("attributes value 不能为 null");
                }
                copy.put(entry.getKey(), entry.getValue());
            }
        }
        attributes = Collections.unmodifiableMap(copy);
    }

    public static AgentMessage delegate(String id, String from, String to,
                                        String taskId, String instruction) {
        return new AgentMessage(id, from, to, Type.DELEGATE, taskId, instruction, Map.of());
    }

    public static AgentMessage handoff(String id, String from, String to,
                                       String taskId, String instruction, String reason) {
        Map<String, String> attributes = (reason == null || reason.isBlank())
                ? Map.of() : Map.of("reason", reason);
        return new AgentMessage(id, from, to, Type.HANDOFF, taskId, instruction, attributes);
    }

    public static AgentMessage result(String id, String from, String to,
                                      String taskId, String answer) {
        return new AgentMessage(id, from, to, Type.RESULT, taskId, answer, Map.of());
    }

    public static AgentMessage error(String id, String from, String to,
                                     String taskId, String error) {
        return new AgentMessage(id, from, to, Type.ERROR, taskId, error, Map.of());
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
```

Worker 接口与三种互斥结果：

```java
package com.example.agent.core.multi;

/**
 * 一个可被 Supervisor 委派/交接的 Agent。
 * 它只收到发给自己的 AgentMessage，不直接访问其他 Agent 的私有上下文。
 */
public interface WorkerAgent {

    AgentCard card();

    WorkerResult handle(AgentMessage message);
}
```

```java
package com.example.agent.core.multi;

/**
 * Worker 一次处理的明确结果：完成并给答案、请求交接给另一个 Agent，或失败。
 * 三种状态互斥，避免“既返回了答案又要求转交”这类模糊协议。
 */
public record WorkerResult(Status status, String answer,
                           String handoffTarget, String handoffInstruction, String error) {

    public enum Status {
        DONE, HANDOFF, FAILED
    }

    public WorkerResult {
        if (status == null) {
            throw new IllegalArgumentException("status 不能为空");
        }
        switch (status) {
            case DONE -> {
                requireText(answer, "DONE 的 answer");
                handoffTarget = null;
                handoffInstruction = null;
                error = null;
            }
            case HANDOFF -> {
                requireText(handoffTarget, "HANDOFF 的 handoffTarget");
                requireText(handoffInstruction, "HANDOFF 的 handoffInstruction");
                answer = null;
                error = null;
            }
            case FAILED -> {
                requireText(error, "FAILED 的 error");
                answer = null;
                handoffTarget = null;
                handoffInstruction = null;
            }
        }
    }

    public static WorkerResult done(String answer) {
        return new WorkerResult(Status.DONE, answer, null, null, null);
    }

    public static WorkerResult handoff(String target, String instruction) {
        return new WorkerResult(Status.HANDOFF, null, target, instruction, null);
    }

    public static WorkerResult failed(String error) {
        return new WorkerResult(Status.FAILED, null, null, null, error);
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
```

轨迹事件与主管决策：

```java
package com.example.agent.core.multi;

/**
 * 单次协作的轨迹事件：委派、交接、Worker 成功/失败、最终回答或错误。
 * 用于调试多 Agent 的失败传播、成本与循环问题。
 */
public record TraceEvent(int seq, Kind kind, String from, String to,
                         String taskId, String detail) {

    public enum Kind {
        DELEGATE, HANDOFF, WORKER_DONE, WORKER_FAILED, FINAL, ERROR
    }

    public TraceEvent {
        if (seq < 1) {
            throw new IllegalArgumentException("seq 必须 >= 1");
        }
        if (kind == null) {
            throw new IllegalArgumentException("kind 不能为空");
        }
        requireText(from, "from");
        requireText(to, "to");
        requireText(taskId, "taskId");
        requireText(detail, "detail");
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
```

```java
package com.example.agent.core.multi;

/**
 * Supervisor 的决策：委派给一个 Worker 并给出指令，或完成并给出最终回答。
 */
public record RoutingDecision(Action action, String workerId, String instruction,
                              String finalAnswer) {

    public enum Action {
        DELEGATE, FINAL
    }

    public RoutingDecision {
        if (action == null) {
            throw new IllegalArgumentException("action 不能为空");
        }
        switch (action) {
            case DELEGATE -> {
                requireText(workerId, "DELEGATE 的 workerId");
                requireText(instruction, "DELEGATE 的 instruction");
                finalAnswer = null;
            }
            case FINAL -> {
                requireText(finalAnswer, "FINAL 的 finalAnswer");
                workerId = null;
                instruction = null;
            }
        }
    }

    public static RoutingDecision delegate(String workerId, String instruction) {
        return new RoutingDecision(Action.DELEGATE, workerId, instruction, null);
    }

    public static RoutingDecision done(String finalAnswer) {
        return new RoutingDecision(Action.FINAL, null, null, finalAnswer);
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
```

```java
package com.example.agent.core.multi;

import java.util.List;

/**
 * 主管路由器：根据目标、可用 Agent 卡片和已有轨迹，决定下一步委派给谁或结束。
 */
public interface SupervisorRouter {

    RoutingDecision decide(String goal, List<AgentCard> cards, List<TraceEvent> trace);
}
```

### 3.2 交接策略与编排核心

交接策略默认拒绝所有 Worker 间交接，只允许显式配置的边：

```java
package com.example.agent.core.multi;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 交接策略：默认拒绝所有 Worker 之间的交接，只允许显式配置的边。
 * 把交接限制成有向白名单，可减少越权转交和无意义的环形交接。
 */
public final class HandoffPolicy {

    private final Map<String, Set<String>> allowed;

    private HandoffPolicy(Builder builder) {
        Map<String, Set<String>> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Set<String>> entry : builder.allowed.entrySet()) {
            copy.put(entry.getKey(), Set.copyOf(entry.getValue()));
        }
        this.allowed = Map.copyOf(copy);
    }

    public boolean allows(String from, String to) {
        if (from == null || from.isBlank() || to == null || to.isBlank()) {
            return false;
        }
        Set<String> targets = allowed.get(from);
        return targets != null && targets.contains(to);
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {

        private final Map<String, Set<String>> allowed = new LinkedHashMap<>();

        public Builder allow(String from, String to) {
            if (from == null || from.isBlank() || to == null || to.isBlank()) {
                throw new IllegalArgumentException("交接的 from/to 不能为空");
            }
            if (from.equals(to)) {
                throw new IllegalArgumentException("不允许自己交接给自己: " + from);
            }
            allowed.computeIfAbsent(from, key -> new LinkedHashSet<>()).add(to);
            return this;
        }

        public HandoffPolicy build() {
            return new HandoffPolicy(this);
        }
    }
}
```

主管运行结果包含最终答案、完整轨迹、调用次数、交接次数或错误：

```java
package com.example.agent.core.multi;

import java.util.List;

/**
 * Supervisor 一次协作的运行结果与完整轨迹。
 */
public record SupervisorResult(Status status, String answer, List<TraceEvent> trace,
                               int workerCalls, int handoffs, String error) {

    public enum Status {
        COMPLETED, FAILED
    }

    public SupervisorResult {
        if (status == null) {
            throw new IllegalArgumentException("status 不能为空");
        }
        if (workerCalls < 0) {
            throw new IllegalArgumentException("workerCalls 不能为负数");
        }
        if (handoffs < 0) {
            throw new IllegalArgumentException("handoffs 不能为负数");
        }
        trace = trace == null ? List.of() : List.copyOf(trace);
        if (status == Status.COMPLETED) {
            requireText(answer, "COMPLETED 的 answer");
            error = null;
        } else {
            requireText(error, "FAILED 的 error");
            answer = null;
        }
    }

    public boolean completed() {
        return status == Status.COMPLETED;
    }

    public boolean failed() {
        return status == Status.FAILED;
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
```

`SupervisorAgent` 负责路由、委派、交接链、预算和失败传播：

```java
package com.example.agent.core.multi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Supervisor 多 Agent 编排：
 * 主管按卡片路由委派；Worker 可显式交接；每次调用与交接都记录轨迹。
 * 所有失败（未知 Agent、不允许的交接、Worker 失败、循环交接、超出调用预算）都返回 FAILED 结果。
 */
public final class SupervisorAgent {

    public static final String SUPERVISOR_ID = "supervisor";

    private final SupervisorRouter router;
    private final Map<String, WorkerAgent> workers;
    private final List<AgentCard> cards;
    private final HandoffPolicy handoffPolicy;
    private final int maxSteps;

    public SupervisorAgent(SupervisorRouter router, Map<String, WorkerAgent> workers,
                           HandoffPolicy handoffPolicy, int maxSteps) {
        if (maxSteps < 1) {
            throw new IllegalArgumentException("maxSteps 必须 >= 1");
        }
        this.router = Objects.requireNonNull(router, "router");
        this.handoffPolicy = Objects.requireNonNull(handoffPolicy, "handoffPolicy");
        if (workers == null || workers.isEmpty()) {
            throw new IllegalArgumentException("至少需要 1 个 WorkerAgent");
        }
        Map<String, WorkerAgent> workerCopy = new LinkedHashMap<>();
        List<AgentCard> cardList = new ArrayList<>();
        for (Map.Entry<String, WorkerAgent> entry : workers.entrySet()) {
            String key = entry.getKey();
            WorkerAgent worker = entry.getValue();
            if (key == null || key.isBlank()) {
                throw new IllegalArgumentException("Worker 注册 key 不能为空");
            }
            if (worker == null) {
                throw new IllegalArgumentException("Worker 不能为空: " + key);
            }
            AgentCard card = worker.card();
            if (card == null) {
                throw new IllegalArgumentException("Worker 的 card 不能为空: " + key);
            }
            if (!key.equals(card.id())) {
                throw new IllegalArgumentException("Worker 注册 key 必须等于 card.id: "
                        + key + " != " + card.id());
            }
            workerCopy.put(key, worker);
            cardList.add(card);
        }
        this.workers = Collections.unmodifiableMap(workerCopy);
        this.cards = List.copyOf(cardList);
        this.maxSteps = maxSteps;
    }

    public SupervisorResult run(String taskId, String goal) {
        requireText(taskId, "taskId");
        requireText(goal, "goal");
        RunState run = new RunState(taskId);

        while (true) {
            RoutingDecision decision;
            try {
                decision = router.decide(goal, cards, List.copyOf(run.trace));
            } catch (RuntimeException e) {
                return run.fail("主管路由失败: " + messageOf(e));
            }
            if (decision == null) {
                return run.fail("主管路由返回空决策");
            }
            if (decision.action() == RoutingDecision.Action.FINAL) {
                run.add(TraceEvent.Kind.FINAL, SUPERVISOR_ID, "user", decision.finalAnswer());
                return new SupervisorResult(SupervisorResult.Status.COMPLETED,
                        decision.finalAnswer(), List.copyOf(run.trace),
                        run.workerCalls, run.handoffs, null);
            }

            String workerId = decision.workerId();
            if (!workers.containsKey(workerId)) {
                return run.fail("主管选择了未知 Agent: " + workerId);
            }
            run.add(TraceEvent.Kind.DELEGATE, SUPERVISOR_ID, workerId, decision.instruction());
            SupervisorResult failure = executeWithHandoff(run, workerId, decision.instruction());
            if (failure != null) {
                return failure;
            }
        }
    }

    /**
     * 执行一个 Worker；如果它请求交接，则继续交给目标 Worker，直到某个 Worker 完成或失败。
     * visited 检测的是同一次交接链中的重复节点；跨轮次的重复委派由 maxSteps 控制。
     */
    private SupervisorResult executeWithHandoff(RunState run, String firstWorkerId,
                                                String firstInstruction) {
        String currentId = firstWorkerId;
        AgentMessage.Type messageType = AgentMessage.Type.DELEGATE;
        String messageFrom = SUPERVISOR_ID;
        String content = firstInstruction;
        Set<String> visited = new LinkedHashSet<>();

        while (true) {
            if (run.workerCalls >= maxSteps) {
                return run.fail("超过最大 Agent 调用次数: " + maxSteps);
            }
            if (!visited.add(currentId)) {
                return run.fail("检测到 Agent 循环交接: " + currentId);
            }
            WorkerAgent worker = workers.get(currentId);
            if (worker == null) {
                return run.fail("未知 Agent: " + currentId);
            }

            int callNumber = ++run.workerCalls;
            AgentMessage message = new AgentMessage(run.taskId + "-m" + callNumber,
                    messageFrom, currentId, messageType, run.taskId, content, Map.of());
            WorkerResult result;
            try {
                result = worker.handle(message);
            } catch (RuntimeException e) {
                result = WorkerResult.failed("Worker 异常: " + messageOf(e));
            }
            if (result == null) {
                result = WorkerResult.failed("Worker 返回空结果");
            }

            if (result.status() == WorkerResult.Status.DONE) {
                run.add(TraceEvent.Kind.WORKER_DONE, currentId, SUPERVISOR_ID, result.answer());
                return null;
            }
            if (result.status() == WorkerResult.Status.FAILED) {
                run.add(TraceEvent.Kind.WORKER_FAILED, currentId, SUPERVISOR_ID, result.error());
                return run.fail("Agent " + currentId + " 失败: " + result.error());
            }

            String target = result.handoffTarget();
            if (!workers.containsKey(target)) {
                return run.fail("Agent " + currentId + " 转交到未知目标: " + target);
            }
            if (target.equals(currentId)) {
                return run.fail("Agent 不能转交给自己: " + target);
            }
            if (!handoffPolicy.allows(currentId, target)) {
                return run.fail("不允许的转交: " + currentId + " -> " + target);
            }

            String fromId = currentId;
            run.handoffs++;
            run.add(TraceEvent.Kind.HANDOFF, fromId, target, result.handoffInstruction());
            currentId = target;
            messageType = AgentMessage.Type.HANDOFF;
            messageFrom = fromId;
            content = result.handoffInstruction();
        }
    }

    private static final class RunState {
        private final String taskId;
        private final List<TraceEvent> trace = new ArrayList<>();
        private int seq;
        private int workerCalls;
        private int handoffs;

        private RunState(String taskId) {
            this.taskId = taskId;
        }

        private void add(TraceEvent.Kind kind, String from, String to, String detail) {
            trace.add(new TraceEvent(++seq, kind, from, to, taskId, detail));
        }

        private SupervisorResult fail(String error) {
            String safe = (error == null || error.isBlank()) ? "未知错误" : error;
            add(TraceEvent.Kind.ERROR, SUPERVISOR_ID, "user", safe);
            return new SupervisorResult(SupervisorResult.Status.FAILED, null,
                    List.copyOf(trace), workerCalls, handoffs, safe);
        }
    }

    private static String messageOf(RuntimeException e) {
        String message = e.getMessage();
        return (message == null || message.isBlank()) ? e.getClass().getSimpleName() : message;
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
```

### 3.3 模型驱动的 Supervisor 与 Worker

模型输出统一走 JSON 解析工具（容忍 Markdown 代码块包裹）：

```java
package com.example.agent.core.multi;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 解析模型返回的 JSON 对象：容忍 Markdown 代码块包裹，并截取首尾花括号之间的内容。
 */
final class JsonOutput {

    private static final String FENCE = "`".repeat(3);

    private JsonOutput() {
    }

    static JsonNode parseObject(ObjectMapper mapper, String content) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("模型输出为空");
        }
        String text = content.trim();
        if (text.startsWith(FENCE)) {
            int firstBreak = text.indexOf('\n');
            if (firstBreak >= 0) {
                text = text.substring(firstBreak + 1);
            }
            if (text.endsWith(FENCE)) {
                text = text.substring(0, text.length() - FENCE.length());
            }
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("模型输出中没有 JSON 对象");
        }
        try {
            JsonNode node = mapper.readTree(text.substring(start, end + 1));
            if (node == null || !node.isObject()) {
                throw new IllegalArgumentException("模型输出不是 JSON 对象");
            }
            return node;
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("模型输出不是合法 JSON: " + e.getOriginalMessage(), e);
        }
    }
}
```

主管用模型选择下一个 Worker 或给出最终回答：

```java
package com.example.agent.core.multi;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Objects;

/**
 * 用模型做 Supervisor 路由：输入目标、Agent 卡片和已有轨迹，输出 JSON 决策。
 */
public final class LlmSupervisorRouter implements SupervisorRouter {

    private final ChatModel model;
    private final ObjectMapper mapper;

    public LlmSupervisorRouter(ChatModel model) {
        this(model, new ObjectMapper());
    }

    public LlmSupervisorRouter(ChatModel model, ObjectMapper mapper) {
        this.model = Objects.requireNonNull(model, "model");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    @Override
    public RoutingDecision decide(String goal, List<AgentCard> cards, List<TraceEvent> trace) {
        StringBuilder cardsText = new StringBuilder();
        if (cards == null || cards.isEmpty()) {
            cardsText.append("（无）\n");
        } else {
            for (AgentCard card : cards) {
                cardsText.append("- id=").append(card.id())
                        .append(" | 名称=").append(card.name())
                        .append(" | 说明=").append(card.description())
                        .append(" | 技能=").append(String.join("、", card.skills()))
                        .append('\n');
            }
        }
        StringBuilder traceText = new StringBuilder();
        if (trace == null || trace.isEmpty()) {
            traceText.append("（无）");
        } else {
            for (TraceEvent event : trace) {
                traceText.append(event.seq()).append(". ")
                        .append(event.kind()).append(" | ")
                        .append(event.from()).append(" -> ").append(event.to())
                        .append(" | ").append(event.detail()).append('\n');
            }
        }

        String systemPrompt = "你是多 Agent 团队的主管（supervisor）。根据目标、可用 Agent 卡片和已有事件记录做下一步决策。\n"
                + "规则：只能委派给卡片中的 id；每次只委派 1 个 Agent；只有在已有结果足以回答目标时才 final；"
                + "不要编造未返回的信息；避免无意义地重复委派同一个 Agent。\n"
                + "只输出 JSON，不要 Markdown，不要解释。格式：\n"
                + "委派：{\"action\":\"delegate\",\"worker\":\"卡片 id\",\"instruction\":\"给该 Agent 的完整、自包含任务说明\"}\n"
                + "结束：{\"action\":\"final\",\"answer\":\"面向用户的最终回答\"}";
        String userPrompt = "目标：\n" + goal + "\n\n可用 Agent：\n" + cardsText
                + "\n已有事件：\n" + traceText;

        ChatResponse response = model.chat(List.of(
                Message.system(systemPrompt),
                Message.user(userPrompt)), List.of());
        String content = response.firstMessage().content();
        JsonNode root = JsonOutput.parseObject(mapper, content);
        String action = root.path("action").asText("").trim();
        if ("delegate".equals(action)) {
            return RoutingDecision.delegate(
                    requireText(root, "worker"), requireText(root, "instruction"));
        }
        if ("final".equals(action)) {
            return RoutingDecision.done(requireText(root, "answer"));
        }
        throw new IllegalArgumentException("主管输出 action 非法: " + action);
    }

    private static String requireText(JsonNode root, String field) {
        JsonNode node = root.path(field);
        if (!node.isTextual() || node.asText().isBlank()) {
            throw new IllegalArgumentException("主管输出缺少字段: " + field);
        }
        return node.asText().trim();
    }
}
```

角色 Worker 只看到自己的系统提示词与收到的消息，输出完成/交接/失败 JSON：

```java
package com.example.agent.core.multi;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 用模型实现的角色 Worker：每个 Worker 有自己的系统提示词和角色边界，
 * 只读取发给自己的 AgentMessage，输出 JSON 决定完成、交接或失败。
 */
public final class LlmRoleWorker implements WorkerAgent {

    private final AgentCard card;
    private final Set<String> handoffTargets;
    private final String roleSystemPrompt;
    private final ChatModel model;
    private final ObjectMapper mapper;

    public LlmRoleWorker(AgentCard card, Set<String> handoffTargets,
                         String roleSystemPrompt, ChatModel model) {
        this(card, handoffTargets, roleSystemPrompt, model, new ObjectMapper());
    }

    LlmRoleWorker(AgentCard card, Set<String> handoffTargets, String roleSystemPrompt,
                  ChatModel model, ObjectMapper mapper) {
        this.card = Objects.requireNonNull(card, "card");
        if (roleSystemPrompt == null || roleSystemPrompt.isBlank()) {
            throw new IllegalArgumentException("roleSystemPrompt 不能为空");
        }
        if (model == null) {
            throw new IllegalArgumentException("model 不能为空");
        }
        Set<String> targets = new LinkedHashSet<>();
        if (handoffTargets != null) {
            for (String target : handoffTargets) {
                if (target == null || target.isBlank()) {
                    throw new IllegalArgumentException("handoffTarget 不能为空");
                }
                targets.add(target);
            }
        }
        this.handoffTargets = Collections.unmodifiableSet(targets);
        this.roleSystemPrompt = roleSystemPrompt;
        this.model = model;
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    @Override
    public AgentCard card() {
        return card;
    }

    @Override
    public WorkerResult handle(AgentMessage message) {
        Objects.requireNonNull(message, "message");
        String systemPrompt = buildSystemPrompt();
        String userPrompt = "任务ID：" + message.taskId()
                + "\n消息类型：" + message.type()
                + "\n来自：" + message.from()
                + "\n任务内容：\n" + message.content()
                + (message.attributes().isEmpty() ? "" : "\n附加属性：" + message.attributes());

        String content;
        try {
            ChatResponse response = model.chat(List.of(
                    Message.system(systemPrompt),
                    Message.user(userPrompt)), List.of());
            content = response.firstMessage().content();
        } catch (RuntimeException e) {
            return WorkerResult.failed("模型调用失败: " + messageOf(e));
        }
        try {
            JsonNode root = JsonOutput.parseObject(mapper, content);
            return toResult(root);
        } catch (RuntimeException e) {
            return WorkerResult.failed("模型输出无法解析: " + messageOf(e));
        }
    }

    private String buildSystemPrompt() {
        StringBuilder sb = new StringBuilder();
        sb.append("你是「").append(card.name()).append("」（id=").append(card.id()).append("）。\n")
                .append("角色说明：").append(card.description()).append('\n')
                .append("技能：").append(card.skills().isEmpty()
                        ? "（无）" : String.join("、", card.skills())).append('\n')
                .append("角色要求：").append(roleSystemPrompt).append('\n')
                .append("你只能看到发给你的消息，不要假设其他 Agent 的私有上下文。\n")
                .append("只输出 JSON，不要 Markdown，不要解释。格式：\n")
                .append("完成：{\"status\":\"done\",\"answer\":\"...\"}\n")
                .append("转交：{\"status\":\"handoff\",\"target\":\"目标 Agent id\",\"instruction\":\"给目标 Agent 的完整、自包含说明\"}\n")
                .append("失败：{\"status\":\"failed\",\"error\":\"...\"}\n");
        if (handoffTargets.isEmpty()) {
            sb.append("你不允许转交，只能完成或报告失败。\n");
        } else {
            sb.append("允许转交的目标：").append(String.join("、", handoffTargets))
                    .append("。只有确实需要其他专长时才转交。\n");
        }
        return sb.toString();
    }

    private WorkerResult toResult(JsonNode root) {
        String status = root.path("status").asText("").trim();
        switch (status) {
            case "done" -> {
                return WorkerResult.done(requireText(root, "answer"));
            }
            case "handoff" -> {
                String target = requireText(root, "target");
                String instruction = requireText(root, "instruction");
                if (!handoffTargets.contains(target)) {
                    return WorkerResult.failed("模型选择了未允许的转交目标: " + target);
                }
                return WorkerResult.handoff(target, instruction);
            }
            case "failed" -> {
                return WorkerResult.failed(requireText(root, "error"));
            }
            default -> {
                return WorkerResult.failed("模型输出 status 非法: "
                        + (status.isEmpty() ? "（空）" : status));
            }
        }
    }

    private static String requireText(JsonNode root, String field) {
        JsonNode node = root.path(field);
        if (!node.isTextual() || node.asText().isBlank()) {
            throw new IllegalArgumentException("缺少字段: " + field);
        }
        return node.asText().trim();
    }

    private static String messageOf(RuntimeException e) {
        String message = e.getMessage();
        return (message == null || message.isBlank()) ? e.getClass().getSimpleName() : message;
    }
}
```

### 3.4 示例团队与入口

`SupportTeam` 定义三个角色：订单核对员、退款初审员、退款复核专员：

```java
package com.example.agent.a07;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.multi.AgentCard;
import com.example.agent.core.multi.LlmRoleWorker;
import com.example.agent.core.multi.WorkerAgent;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 售后退款客服团队：三个角色各司其职。
 * order 只核对事实；refund 做初审并按规则交接；refund_specialist 做最终复核。
 */
public final class SupportTeam {

    public static final String ORDER = "order";
    public static final String REFUND = "refund";
    public static final String REFUND_SPECIALIST = "refund_specialist";

    private SupportTeam() {
    }

    public static Map<String, WorkerAgent> build(ChatModel model) {
        Objects.requireNonNull(model, "model");
        Map<String, WorkerAgent> team = new LinkedHashMap<>();

        team.put(ORDER, new LlmRoleWorker(
                new AgentCard(ORDER, "订单核对员",
                        "核对订单号、金额、支付天数、是否发货、是否有凭证；只报告事实，不做退款决定，不编造缺失字段。",
                        List.of("订单核对", "事实提取")),
                Set.of(),
                "只依据消息中给出的事实复述订单关键信息；缺少关键字段时明确说明缺少哪些字段；不要给出退款结论。",
                model));

        team.put(REFUND, new LlmRoleWorker(
                new AgentCard(REFUND, "退款初审员",
                        "按退款政策初审：金额超过 200 元或已发货的申请必须转交退款复核专员；不符合条件的给出拒绝理由。",
                        List.of("退款政策初审")),
                Set.of(REFUND_SPECIALIST),
                "政策：支付后 7 天内且未发货、金额不超过 200 元 → 可直接完成并说明自动通过；"
                        + "超过 7 天，或已发货但未提供凭证 → 直接完成并说明拒绝理由；"
                        + "金额超过 200 元，或已发货且未超过 7 天并有凭证 → 必须转交 refund_specialist 复核，不要自行给出最终结论。",
                model));

        team.put(REFUND_SPECIALIST, new LlmRoleWorker(
                new AgentCard(REFUND_SPECIALIST, "退款复核专员",
                        "复核高金额或已发货的退款申请，依据事实给出明确结论与依据。",
                        List.of("退款复核", "例外处理")),
                Set.of(),
                "依据政策给出最终结论：超过 7 天或已发货无凭证 → 拒绝；已发货订单不能直接退款，需在收货后按退货流程办理；"
                        + "未发货且未超期 → 可以退款。说明依据，不能转交。",
                model));

        return Collections.unmodifiableMap(team);
    }
}
```

`Main` 创建 Supervisor、配置 `refund → refund_specialist` 交接白名单，并打印完整轨迹：

```java
package com.example.agent.a07;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.OpenAiCompatibleClient;
import com.example.agent.core.multi.HandoffPolicy;
import com.example.agent.core.multi.LlmSupervisorRouter;
import com.example.agent.core.multi.SupervisorAgent;
import com.example.agent.core.multi.SupervisorResult;
import com.example.agent.core.multi.TraceEvent;
import com.example.agent.core.multi.WorkerAgent;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.UUID;

/**
 * A7 入口：Supervisor 根据卡片选择角色，退款初审员按规则交接给复核专员；
 * 每一步都记录在轨迹中，失败会沿轨迹明确返回。
 */
public class Main {

    public static void main(String[] args) {
        String apiKey = System.getenv("LLM_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("缺少环境变量 LLM_API_KEY，示例不会发起真实调用。");
            System.err.println("用法（在仓库根目录执行）：");
            System.err.println("  LLM_API_KEY=sk-xxx mvn -q -DskipTests -pl a07-multi-agent -am package exec:java");
            System.exit(1);
        }
        String baseUrl = envOrDefault("LLM_BASE_URL", "https://api.deepseek.com");
        String modelName = envOrDefault("LLM_MODEL", "deepseek-chat");
        ChatModel model = new OpenAiCompatibleClient(baseUrl, apiKey, modelName);
        ObjectMapper mapper = new ObjectMapper();

        Map<String, WorkerAgent> team = SupportTeam.build(model);
        HandoffPolicy handoffPolicy = HandoffPolicy.builder()
                .allow(SupportTeam.REFUND, SupportTeam.REFUND_SPECIALIST)
                .build();
        SupervisorAgent supervisor = new SupervisorAgent(
                new LlmSupervisorRouter(model, mapper), team, handoffPolicy, 8);

        String goal = args.length > 0
                ? String.join(" ", args)
                : "客户订单 ORD-1001：金额 880 元，支付后 3 天，已发货，客户已提供凭证。"
                + "客户申请退款，请先核对订单信息，再由退款专员复核并给出最终处理结论。";
        String taskId = "support-" + UUID.randomUUID().toString().substring(0, 8);

        SupervisorResult result;
        try {
            result = supervisor.run(taskId, goal);
        } catch (RuntimeException e) {
            System.out.println("运行异常：" + e.getMessage());
            System.exit(1);
            return;
        }

        System.out.println("任务ID：" + taskId);
        System.out.println("目标：" + goal);
        System.out.printf("状态：%s，Worker 调用 %d 次，交接 %d 次%n",
                result.status(), result.workerCalls(), result.handoffs());
        if (result.error() != null) {
            System.out.println("错误：" + result.error());
        }
        System.out.println("执行轨迹：");
        for (TraceEvent event : result.trace()) {
            System.out.printf("  %d. %-13s %s -> %s | %s%n",
                    event.seq(), event.kind(), event.from(), event.to(),
                    abbreviate(event.detail(), 180));
        }
        if (result.completed()) {
            System.out.println("最终回答：" + result.answer());
        } else {
            System.exit(1);
        }
    }

    private static String abbreviate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max) + "...";
    }

    private static String envOrDefault(String key, String fallback) {
        String value = System.getenv(key);
        return (value == null || value.isBlank()) ? fallback : value;
    }
}
```

主管和 Worker 输出的 JSON 形状：

```text
主管：{"action":"delegate","worker":"refund","instruction":"按退款政策初审 ORD-1001"}
      {"action":"final","answer":"最终回答"}

Worker：{"status":"done","answer":"..."}
        {"status":"handoff","target":"refund_specialist","instruction":"..."}
        {"status":"failed","error":"..."}
```

在仓库根目录运行：

```bash
# 离线跑全部单测
mvn -q -o test

# 真实调用（需要 Key）
export LLM_API_KEY=sk-xxx
mvn -q -DskipTests -pl a07-multi-agent -am package exec:java
```

---

## 四、核心机制走读

### 4.1 分工与隔离：谁能看到什么

![消息与轨迹](07-多Agent-figs/fig2-message-and-trace.png)

示例里三种角色的边界是：

| 角色 | 能做什么 | 不能做什么 | 可交接给 |
|---|---|---|---|
| `order` 订单核对员 | 从收到的任务中提取并复述订单事实 | 做退款决定、编造缺失字段 | 无 |
| `refund` 退款初审员 | 按政策初审，给出自动通过/拒绝理由 | 对高金额或已发货申请直接拍板 | `refund_specialist` |
| `refund_specialist` 退款复核专员 | 依据事实给出最终处理结论与依据 | 再转交、再要其他角色信息 | 无 |

隔离不只是“提示词不同”，还体现在代码上：

- `SupervisorAgent` 只把 `AgentCard` 列表给路由器，看不到 `LlmRoleWorker` 的私有 `roleSystemPrompt`；
- Worker 的 `handle` 只收到一条 `AgentMessage`，没有其他 Agent 的对话记录；
- 订单核对员的结果通过 `TraceEvent(WORKER_DONE)` 进入主管可见的轨迹，而不是直接私聊退款初审员；
- 退款初审员要交接时，必须把“复核所需事实”写进 `instruction`，因为复核专员看不到它刚才看到的消息。

这带来一个重要的工程习惯：**给另一个 Agent 的指令必须自包含**。只写“请处理一下刚才那个订单”就是故障源，至少要带订单号、金额、关键状态和上下文边界。

### 4.2 消息协议、交接与轨迹

一次完整协作的轨迹（测试脚本场景）：

1. 主管 `DELEGATE` 给 `order`；
2. `order` 返回 `WORKER_DONE`；
3. 主管 `DELEGATE` 给 `refund`；
4. `refund` 交出 `HANDOFF` 给 `refund_specialist`；
5. `refund_specialist` 返回 `WORKER_DONE`；
6. 主管 `FINAL` 给用户。

关键约定：

- **`taskId` 贯穿全链路**：本示例用 `taskId + "-m" + callNumber` 生成消息 id；调试时可以按任务串起所有消息和事件；
- **交接不是“对话转发”**：Supervisor 收到 Worker 的 `WorkerResult.handoff` 后，校验目标存在、不是自己、在 `HandoffPolicy` 白名单内，再构造一条 `HANDOFF` 类型的 `AgentMessage` 交给目标；目标完成后，控制权返回主管继续下一轮路由；
- **一次交接链内检测循环**：`visited` 记录当前交接链经过的 Agent，A→B→A 会在第二次准备进入 A 时失败；跨轮次重复委派由 `maxSteps` 总调用上限约束；
- **失败早暴露**：Worker 返回 `FAILED` 时，主管记录 `WORKER_FAILED` 与 `ERROR` 并立刻结束，不会把失败内容包装成成功答案。

示例的轨迹中，`workerCalls` 统计 Worker 调用次数（包含被交接的目标），`handoffs` 统计被允许的交接次数。主管路由轮次不计入 `workerCalls`，但真实系统里每一次路由都是一次模型调用，计入成本时要加回来。

### 4.3 失败传播：五种失败都要有结果

![多 Agent 的代价与失败边界](07-多Agent-figs/fig3-cost-and-failure.png)

`SupervisorAgent` 把以下情况都转换为 `FAILED` 结果，并保留轨迹：

| 失败场景 | 发生位置 | 结果与轨迹 |
|---|---|---|
| 主管路由抛异常/返回空 | 调 `SupervisorRouter.decide` | `FAILED`，ERROR；已发生轨迹保留 |
| 主管选择不存在的 Agent | `SupervisorAgent.run` | `FAILED`，ERROR；不产生 Worker 调用 |
| Worker 抛异常或返回空 | `executeWithHandoff` | 转为 `WORKER_FAILED` + ERROR；Worker 调用次数已计 |
| Worker 返回 `FAILED` | 同上 | 记录 `WORKER_FAILED`，错误包含 Agent 与原始原因 |
| 交接给未知目标/自己/不在白名单 | 同上 | `FAILED`，目标不被执行，`handoffs` 不增加 |
| 交接链循环 | `visited` 检测 | `FAILED`，错误包含循环节点 |
| 超过 `maxSteps` | 每次调用 Worker 前 | `FAILED`，错误说明上限 |

`SupervisorAgent` 构造时还会校验：至少一个 Worker、注册 key 等于 `AgentCard.id`、`maxSteps >= 1`；`LlmRoleWorker` 对模型输出做协议校验：未知 status、缺字段、未允许的交接目标、无法解析的 JSON 都变成 `WorkerResult.failed`。特别注意：模型要求交接给未授权目标时，是 Worker 返回失败，而不是“忽略限制硬转”。

### 4.4 成本：每一跳都是模型调用

在示例实现里，Supervisor 和每个 Worker 都是模型调用：

- 主管每轮决策 1 次模型调用；
- 每个 Worker 的 `handle` 1 次模型调用；
- 一次交接没有额外主管调用，但多了一次 Worker 调用；
- 测试场景共 3 次主管调用 + 3 次 Worker 调用 = **6 次模型调用、1 次交接**。

若团队有 3 个角色、任务平均经过 2 次委派 + 1 次交接，再叠加主管最终汇总，很容易到 6–10 次调用。串行执行还会叠加延迟；如果让 Worker 之间群聊，调用数会更快失控。

所以多 Agent 设计第一条原则是：**能用工作流、单 Agent 或确定性 Worker 完成的，别拆成多个 LLM Agent。** 角色拆分应该由真实的专长/权限边界驱动，而不是为了架构好看。

### 4.5 调试：先看轨迹，再看消息

`SupervisorResult.trace` 是最小可用的调试设施：

- 每条事件有递增 `seq`、类型 `kind`、`from`/`to`、`taskId`、`detail`；
- `Main` 打印轨迹并用 `taskId` 关联；测试可以断言事件序列和消息内容；
- 排查顺序建议：先看最后一条 `ERROR` 找失败点，再倒查最近的 `DELEGATE`/`HANDOFF` 看任务如何流转；必要时对照 `WorkerResult` 的原始输出。

本示例的轨迹还不含 token 用量、耗时、模型名与重试次数，这是生产化必须补的。A8 会系统讲评测与可观测性，A10 讲成本核算与可靠性。

---

## 五、工程化与踩坑（Java 视角）

### 5.1 角色隔离

- 每个 Worker 只拿到发给自己的消息；不要把主管的完整历史或别的 Worker 私有提示词拼进去；
- Worker 的提示词、工具、数据权限都按角色最小化；A2 的 `SideEffect` 与人工审批原则在这里同样适用；
- 订单/退款这类业务数据尽量只传必要字段，不传完整用户画像；
- 不要假设“另一个 Agent 知道刚才的事”；交接指令必须自包含。

### 5.2 协议与幂等

- `AgentMessage` 建议带协议版本（本例省略，可在 attributes 中加 `schema=1`）；
- 消息 id 与 taskId 要稳定、可关联；跨进程重试时用于幂等去重；
- 协议字段缺失、JSON 不合法、非法 status 都应显式失败，并带简短可定位原因；
- 对外部 Agent 的 `AgentCard`/消息要做认证与版本校验，不能因为“对方说自己是 specialist”就信任；
- 交接传递的是职责与信息，不是权限凭证；目标 Agent 仍须自行检查权限。

### 5.3 循环、预算与失败

- 白名单限制交接边；循环检测限制单条交接链；`maxSteps` 限制整任务 Worker 调用；
- 示例 `maxSteps=8` 只是起点，应结合团队规模、平均调用数和预算调整；
- Worker 失败默认 fail-fast；生产中可加有界重试、降级到确定性规则或转人工，但每次重试都算一次模型调用，要有独立预算；
- 失败信息返回给用户前要脱敏，不要把堆栈、密钥或内部提示词原样暴露；
- 不要把“失败”静默变成空回答；`SupervisorResult` 明确区分 `COMPLETED` 与 `FAILED`，并带 `error`。

### 5.4 成本与调试

- 记录每次路由与 Worker 的模型名、token 用量、耗时与重试次数（按 taskId 聚合）；
- 控制每个 Worker 的上下文：只给当前任务与必要事实，避免把全部轨迹拼入每个 Worker 的 prompt；
- 能把 Worker 改成确定性实现就改：例如订单查询可以用代码/工具，不需要模型；
- 并行委派能降低延迟但会放大瞬时成本与失败面，先有单线程正确性再并行；
- 不要把 trace 写进无限增长的日志：结构化事件（JSON/OpenTelemetry）更适合检索和告警。

### 5.5 测试与验收

A7 新增 13 个离线用例（agent-core 12 + a07 1），覆盖：

- `SupervisorAgentTest`：顺序委派与最终回答、允许的交接消息、禁用交接、Worker 失败传播、循环交接、未知 Worker、最大调用次数；
- `HandoffPolicyTest`：默认拒绝、显式白名单、非法节点；
- `LlmSupervisorRouterTest`：Markdown 代码块包裹 JSON、委派/最终决策、非法输出；
- `LlmRoleWorkerTest`：done/handoff/failed 解析、禁止目标、坏 JSON、模型异常；
- `SupportTeamTest`：Supervisor → order → refund → HANDOFF → refund_specialist → FINAL 全链路。

`mvn -q -o test` 当前共 91 个测试全部通过（agent-core 76 + a01 1 + a02 3 + a03 1 + a04 2 + a05 1 + a06 6 + a07 1），离线、不需要 Key。无 Key 运行 `a07-multi-agent` 会提示缺少 `LLM_API_KEY` 并退出，不发起网络请求。

### 5.6 常见坑速查

| 坑 | 现象 | 解法 |
|---|---|---|
| 把多 Agent 当目标 | 调用数、延迟、成本翻倍，问题没变简单 | 先问是否真的需要多个角色；能单 Agent/工作流就不拆 |
| 私有上下文泄露 | 角色把内部提示词/用户数据传给别的角色 | 只传自包含 instruction 与必要字段，最小权限 |
| 交接无白名单 | 任意跳转、越权操作、绕开主管 | `HandoffPolicy` 显式白名单 |
| 交接循环 | A→B→A 永远停不下来 | 链内 visited + 任务级 `maxSteps` |
| 把失败静默当完成 | 用户收到空答案或编造答案 | `WorkerResult.failed` 早暴露，`FAILED` 结果保留 error |
| 交接消息无效 | 目标 Agent 不知道上下文 | 交接指令包含 taskId/订单号/金额/关键状态 |
| JSON 协议脆弱 | 模型加解释/代码块导致解析失败 | 容错提取 + fail-closed + 明确失败原因 |
| 调试靠拼接日志 | 不知道谁把任务交给了谁 | 结构化 `TraceEvent`，按 taskId 串联 |
| 以为 A2A 只是换 HTTP | 缺少认证、幂等、版本与脱敏 | 把协议字段与安全治理当第一等公民（A13 展开） |

---

## 六、设计取舍与横向对比

| 方案 | 调用成本 | 可控性 | 适合场景 |
|---|---|---|---|
| 单 Agent（A1–A5） | 最低 | 高 | 任务边界集中、工具数量可控 |
| 显式工作流（A6） | 可控，确定性节点零模型成本 | 最高 | 审批、合规、固定流程 |
| Supervisor + 角色 Worker（A7） | 中高，按轮次累加 | 高，有白名单与轨迹 | 需要多专长、角色权限隔离的任务 |
| 纯 Handoff（去中心化） | 中高，路径不可预测 | 中 | 简单转接、会话式客服（需防循环） |
| 多 Agent 辩论/群聊 | 最高，收敛不确定 | 低 | 探索性研究，不适合强 SLA 业务 |
| 跨组织 A2A | 高，网络与治理复杂 | 取决于协议与认证 | 跨团队/跨厂商 Agent 互操作 |

几个值得明确的取舍：

- **交接后控制权回到主管还是留在目标 Agent？** 示例选择“完成后回到主管”，主管仍能最终汇总与再委派，可控但多一轮路由；纯 Handoff 会把控制权交给目标 Agent，更接近对话转接，但也更难审计；
- **共享内存还是消息传递？** 示例是纯消息传递 + 轨迹，角色边界清晰，但信息要显式带在指令里；如果流程需要共享状态/恢复点，应使用 A6 的工作流状态或受控共享存储，而不是让 Agent 互相猜；
- **每个 Worker 都上 LLM 吗？** 不是。确定性查询、计算、权限校验用代码；需要自然语言理解/生成的节点才用模型，这也是控制成本最有效的手段；
- **A2A 现在要不要实现？** 先把手写 Supervisor、协议字段、白名单、轨迹和失败语义理解清楚，再映射到 A2A；否则很容易只学会框架的胶水代码，不理解治理问题。

---

## 七、动手练习与评估

### 练习 1：给轨迹加上用量与耗时

扩展 `TraceEvent`（或增加单独的用量记录），记录每次模型调用的模型名、输入/输出 token、耗时。统计一次任务的 `(supervisor_calls, worker_calls, handoffs, total_tokens, latency)`；对照单 Agent 版本，回答“多出的 Agent 是否真的提升了成功率”。

### 练习 2：把订单 Worker 改成确定性实现

不改变主管与退款流程，把 `order` 从 `LlmRoleWorker` 换成一个直接解析 `instruction`/提供固定订单数据的 `WorkerAgent`，记录 `workerCalls` 与模型调用次数的变化；为它补测试，确认主管仍然能正确选择角色。

### 练习 3：有界重试与降级

给 `SupervisorAgent` 增加 `maxRetries=1`：Worker 返回 `FAILED` 时允许重试一次；若仍失败再失败返回。要求每次重试都计入 `workerCalls`，并在轨迹中记录 `RETRY` 或清晰标记。思考：对哪些角色重试是安全的（幂等）？

### 练习 4：补协议校验与 A2A 映射

给 `AgentMessage.attributes` 增加 `schema` 与 `deadlineMs` 校验；写一个映射函数，把本地的 `AgentCard`/`AgentMessage` 转成 A2A 风格的 Agent Card/Message 字段，并列出还缺哪些字段（认证、任务状态、Artifact、流式）。

### 练习 5：真实跑一次

```bash
export LLM_API_KEY=sk-xxx
mvn -q -DskipTests -pl a07-multi-agent -am package exec:java
```

观察输出里的任务 id、Worker 调用次数、交接次数与轨迹；如果实际模型没有按预期交接，先检查 `refund` 的角色提示词与主管委派指令是否清楚，再把 `maxSteps` 调小验证失败路径。

### 验收清单

- [ ] `mvn -q -o test` 全部通过（当前 91 个）
- [ ] 主管从卡片列表选择 Worker；Worker 只收到发给自己的 `AgentMessage`
- [ ] `refund` 只能交接给 `refund_specialist`；未配置的交接被拒绝并返回 `FAILED`
- [ ] 交接链循环与超过 `maxSteps` 都被拦截，轨迹保留错误
- [ ] Worker 失败/异常传播为 `FAILED`，不会产生编造的最终回答
- [ ] 支持按 `taskId` 还原完整轨迹与两种结果（COMPLETED/FAILED）
- [ ] 无 Key 时不发网络请求、明确提示退出

### 评估思路

多 Agent 的评估不能只看“最终答案像不像”：

- **任务成功率**：端到端完成率；
- **角色路由准确率**：是否选择了正确的 Worker、是否发生不该有的交接；
- **成本效率**：每任务模型调用次数、token、延迟；相对单 Agent 的增量；
- **失败语义**：失败是否被正确分类与传播，是否避免了“假成功”；
- **安全与隔离**：越权交接拦截率、跨角色/跨用户信息泄露为 0；
- **可观测性**：从轨迹能否还原一次失败。

---

## 八、写在最后

A7 把“多 Agent”落回了工程问题：

- **分工**靠角色卡片与最小权限，而不是把所有上下文倒给所有模型；
- **协作**靠明确的消息信封、委派/交接规则与白名单；
- **代价**是可计算的：每多一轮/一跳，就多一次模型调用、延迟和失败传播路径；
- **调试**靠结构化的 `taskId + TraceEvent + FAILED error`，而不是猜。

下一篇进入评测与可观测性：一个 Agent 到底怎么算“好”？没有评测集、轨迹与指标，前面的优化、提示词和反思都只是自我感觉。

> 下一篇：**A8 · 评测与可观测性：Agent 怎么算“好”**
>
> 系列总纲：[`00-系列总纲.md`](./00-系列总纲.md)
