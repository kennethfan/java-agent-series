# Agent 开发实战 ⑥/13 · 工作流 vs 自主 Agent：边界在哪

**能用确定性代码写死的流程，就不要交给模型即兴决定；真正的不确定性，才值得用 AI 和自主循环。**

> **系列说明**
>
> 「Java Agent 开发实战」第 6 篇（共 13 篇，核心篇）。A5 的规划与反思仍由模型主导；本篇反过来问：哪些步骤根本不该让模型决定，又怎样让人工审批和断点续跑成为系统能力。
>
> **代码基线**：JDK 17（本地 17.0.7）· Maven 3.9.9 · Jackson 2.19.2 · JUnit 5.9.3
>
> **模型协议**：OpenAI 兼容 Chat Completions，默认 DeepSeek（`https://api.deepseek.com` / `deepseek-chat`）；确定性路径不需要模型 Key
>
> **示例工程**：`demos/a06-workflow`，共享核心在 `demos/agent-core`；GitHub 源码：[java-agent-demos / a06-workflow](https://github.com/kennethfan/java-agent-demos/tree/main/a06-workflow)
>
> **本篇目标**：理解工作流与自主 Agent 的边界，手写一个带显式路由、断点存储、人工审批暂停/恢复的小型工作流引擎，并用退款审批示例把“确定性优先”落地。

![工作流还是自主 Agent](06-工作流-vs-自主Agent-figs/fig1-workflow-vs-agent.png)

---

## 一、开篇：这笔退款，不该让模型决定

A5 的 Plan-and-Execute 仍然把每个步骤交给模型执行。但换到一个真实业务问题——售后退款审批——很多判断其实根本不该由模型做主：

- 金额、支付天数、是否发货、有没有凭证，都是结构化字段，用规则就能确定；
- “200 元以内未发货自动通过”“超过 7 天拒绝”，必须每次一致，不能今天通过明天拒绝；
- 高金额或已发货的订单需要人工审批，审批可能发生在几分钟、几小时之后，甚至跨进程；
- 审批人不在线时，流程要能保存现场、退出、之后再恢复，而不是一直占着线程等。

如果全交给 Agent，你会得到不确定的路径、额外的 token 成本、难以审计的分支，以及无法回答“这笔退款为什么被拒”的状态。反过来，如果试图把所有情况都写成复杂 `if/else`，流程又会很快失去结构：暂停、恢复、重试、人工节点、断点、可观测性都得自己硬编码。

这一篇的边界就是：**把可枚举、要一致、需审计的部分放进显式工作流；把需要理解自然语言、需要判断的局部放进节点内的 AI；把需要人负责的节点做成可暂停、可恢复的人工审批。**

示例是退款审批工作流：

- 参数校验、规则判定完全不调用模型；
- 小额未发货订单自动通过，超期/无凭证订单规则拒绝；
- 只有中间路径用 AI 生成风险摘要，再由人工审批；
- 人工节点暂停并写断点，`resume` 后继续，最终批准或拒绝。

---

## 二、背景与问题定义：工作流、Agent 与混合

### 2.1 两种控制方式

| 维度 | 显式工作流 | 自主 Agent（ReAct/Plan） |
|---|---|---|
| 谁决定下一步 | 代码（节点、边、规则） | 模型（工具调用 / 规划） |
| 可预测性 | 高，同输入同路径 | 低，可能随模型输出变化 |
| 成本与延迟 | 可预算；确定性节点零模型成本 | 每步模型调用，需预算 |
| 灵活性 | 只能处理预先定义的路径 | 能应对开放环境与新情况 |
| 审计与重放 | 天然可审计、可恢复 | 依赖轨迹记录，较难一致 |
| 最适合 | 审批、订单、合规、关键业务流程 | 探索、研究、信息不全的开放任务 |
| 失败方式 | 未知路由/节点异常/超时 | 跑偏、循环、幻觉、预算耗尽 |

**确定性优先**不是“不用 AI”，而是：能用代码和规则确定的部分，先用代码固定；把模型放在真正需要理解或生成的节点里。

### 2.2 三个核心概念

- **图（Graph）**：节点（做什么）+ 出边路由（下一步去哪），路由体现为确定性函数或静态目标；
- **状态（State）**：只放可序列化的简单值，随断点保存；
- **断点（Checkpoint）**：记录 `runId`、状态、待执行节点、步骤数、暂停提示或错误；`resume` 从断点继续。

### 2.3 什么时候真的需要工作流引擎？

如果流程只有两三个固定步骤、不需要暂停/恢复、不需要审计，普通的 `if/else` 或函数调用就够了，没必要上引擎。“工作流引擎”的价值在：

- 分支与节点多，显式图比嵌套 `if` 更可读；
- 需要人工暂停、异步恢复；
- 需要崩溃恢复、重试、步骤可见；
- 不同团队用统一方式注册节点和审查路由。

A6 的引擎刻意做小：显式 `WorkflowGraph`、`WorkflowEngine`、`CheckpointStore`、`HumanApprovalNode`；生产里再补并发控制、重试、审计、可观测性。

---

## 三、最小可运行工程

> **本篇源码（GitHub）**：[java-agent-demos / a06-workflow](https://github.com/kennethfan/java-agent-demos/tree/main/a06-workflow) · 共享核心：[agent-core](https://github.com/kennethfan/java-agent-demos/tree/main/agent-core)

A6 在 `agent-core` 新增 `workflow` 包，并增加 `a06-workflow` 模块：

```text
demos/
├── agent-core/src/main/java/com/example/agent/core/workflow/
│   ├── WorkflowStatus.java
│   ├── NodeResult.java
│   ├── WorkflowState.java
│   ├── WorkflowNode.java
│   ├── WorkflowGraph.java
│   ├── Checkpoint.java
│   ├── CheckpointStore.java
│   ├── InMemoryCheckpointStore.java
│   ├── JsonFileCheckpointStore.java
│   ├── HumanApprovalNode.java
│   ├── WorkflowRun.java
│   └── WorkflowEngine.java
└── a06-workflow/src/main/java/com/example/agent/a06/
    ├── RefundWorkflow.java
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
</modules>
```

`a06-workflow` 的 POM 与 A1 相同，入口类换成 `a06.Main`：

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

  <artifactId>a06-workflow</artifactId>
  <name>a06-workflow</name>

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
          <mainClass>com.example.agent.a06.Main</mainClass>
        </configuration>
      </plugin>
    </plugins>
  </build>
</project>
```

### 3.1 运行模型、状态与节点

状态枚举描述一次运行的生命周期：

```java
package com.example.agent.core.workflow;

/**
 * 工作流运行状态。RUNNING 表示可从中断点继续的进行中状态；WAITING_INPUT 表示等待人工输入。
 */
public enum WorkflowStatus {
    RUNNING,
    WAITING_INPUT,
    COMPLETED,
    FAILED
}
```

节点执行后返回“继续、暂停、完成”之一：

```java
package com.example.agent.core.workflow;

/**
 * 节点执行结果：继续沿出边路由、暂停等待人工输入，或直接完成。
 */
public record NodeResult(Type type, String prompt) {

    public enum Type {
        CONTINUE, PAUSE, FINISH
    }

    public NodeResult {
        if (type == null) {
            throw new IllegalArgumentException("type 不能为空");
        }
        if (type == Type.PAUSE) {
            if (prompt == null || prompt.isBlank()) {
                throw new IllegalArgumentException("PAUSE 必须提供非空提示语");
            }
        } else {
            prompt = null;
        }
    }

    public static NodeResult continueNext() {
        return new NodeResult(Type.CONTINUE, null);
    }

    public static NodeResult pause(String prompt) {
        return new NodeResult(Type.PAUSE, prompt);
    }

    public static NodeResult finish() {
        return new NodeResult(Type.FINISH, null);
    }
}
```

状态只接受 JSON 友好的值，并提供类型化读取：

```java
package com.example.agent.core.workflow;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工作流状态：只保存 JSON 友好的简单值，便于断点序列化与跨进程恢复。
 */
public final class WorkflowState {

    private final Map<String, Object> values = new LinkedHashMap<>();

    public WorkflowState() {
    }

    public WorkflowState(Map<String, Object> initial) {
        if (initial != null) {
            initial.forEach(this::put);
        }
    }

    /** value 为 null 时移除该键，避免断点中出现 null 值。 */
    public WorkflowState put(String key, Object value) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("状态键不能为空");
        }
        if (value == null) {
            values.remove(key);
            return this;
        }
        requireJsonFriendly(value);
        values.put(key, value);
        return this;
    }

    public Object get(String key) {
        return values.get(key);
    }

    public boolean contains(String key) {
        return values.containsKey(key);
    }

    public String getString(String key) {
        Object value = values.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof String text) {
            return text;
        }
        throw new IllegalArgumentException("状态键 " + key + " 不是 String");
    }

    public Integer getInt(String key) {
        Object value = values.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        throw new IllegalArgumentException("状态键 " + key + " 不是数字");
    }

    public Boolean getBoolean(String key) {
        Object value = values.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        throw new IllegalArgumentException("状态键 " + key + " 不是 boolean");
    }

    public Map<String, Object> snapshot() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    private static void requireJsonFriendly(Object value) {
        if (value == null || value instanceof String
                || value instanceof Number || value instanceof Boolean) {
            return;
        }
        if (value instanceof List<?> list) {
            for (Object item : list) {
                requireJsonFriendly(item);
            }
            return;
        }
        if (value instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String)) {
                    throw new IllegalArgumentException("Map 的 key 必须是 String");
                }
                requireJsonFriendly(entry.getValue());
            }
            return;
        }
        throw new IllegalArgumentException("状态值必须是 JSON 友好类型: "
                + value.getClass().getName());
    }
}
```

节点就是一个函数接口：

```java
package com.example.agent.core.workflow;

/**
 * 工作流节点。节点可以修改 state，并返回继续、暂停或完成。
 * 节点应尽量幂等；暂停节点在恢复时会被重新执行。
 */
@FunctionalInterface
public interface WorkflowNode {

    NodeResult execute(WorkflowState state);
}
```

### 3.2 图定义与条件路由

`WorkflowGraph` 显式保存节点和每条节点的出边函数，`END` 表示结束：

```java
package com.example.agent.core.workflow;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * 显式工作流图：节点 + 每条节点的出边路由函数。
 * 路由是确定性代码：静态 target 或根据 state 计算下一个节点；END 表示结束。
 */
public final class WorkflowGraph {

    public static final String END = "__END__";

    private final String startNode;
    private final Map<String, WorkflowNode> nodes;
    private final Map<String, Function<WorkflowState, String>> edges;

    private WorkflowGraph(Builder builder) {
        this.startNode = builder.start;
        this.nodes = Map.copyOf(builder.nodes);
        this.edges = Map.copyOf(builder.edges);
    }

    public String startNode() {
        return startNode;
    }

    public boolean hasNode(String name) {
        return nodes.containsKey(name);
    }

    public WorkflowNode node(String name) {
        WorkflowNode node = nodes.get(name);
        if (node == null) {
            throw new IllegalStateException("未知节点: " + name);
        }
        return node;
    }

    public String next(String from, WorkflowState state) {
        Function<WorkflowState, String> edge = edges.get(from);
        if (edge == null) {
            throw new IllegalStateException("节点缺少出边: " + from);
        }
        String next = edge.apply(state);
        if (next == null || next.isBlank()) {
            throw new IllegalStateException("节点路由返回空: " + from);
        }
        return next;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {

        private final Map<String, WorkflowNode> nodes = new LinkedHashMap<>();
        private final Map<String, Function<WorkflowState, String>> edges = new HashMap<>();
        private String start;

        public Builder start(String nodeName) {
            if (nodeName == null || nodeName.isBlank()) {
                throw new IllegalArgumentException("start 节点名不能为空");
            }
            this.start = nodeName;
            return this;
        }

        public Builder node(String name, WorkflowNode node) {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("节点名不能为空");
            }
            if (node == null) {
                throw new IllegalArgumentException("节点不能为空: " + name);
            }
            if (nodes.putIfAbsent(name, node) != null) {
                throw new IllegalArgumentException("节点重复: " + name);
            }
            return this;
        }

        public Builder edge(String from, String target) {
            if (target == null || target.isBlank()) {
                throw new IllegalArgumentException("目标节点不能为空");
            }
            return edge(from, state -> target);
        }

        public Builder edge(String from, Function<WorkflowState, String> router) {
            if (from == null || from.isBlank()) {
                throw new IllegalArgumentException("出边起始节点不能为空");
            }
            if (router == null) {
                throw new IllegalArgumentException("路由函数不能为空");
            }
            if (edges.putIfAbsent(from, router) != null) {
                throw new IllegalArgumentException("节点出边重复: " + from);
            }
            return this;
        }

        public WorkflowGraph build() {
            if (start == null) {
                throw new IllegalArgumentException("必须设置 start 节点");
            }
            if (!nodes.containsKey(start)) {
                throw new IllegalArgumentException("start 节点不存在: " + start);
            }
            for (String from : edges.keySet()) {
                if (!nodes.containsKey(from)) {
                    throw new IllegalArgumentException("出边起始节点不存在: " + from);
                }
            }
            return new WorkflowGraph(this);
        }
    }
}
```

### 3.3 断点与存储

断点记录运行状态、待执行节点、状态快照和步骤数：

```java
package com.example.agent.core.workflow;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 持久化断点：记录运行状态、下一个要执行（或恢复时要重跑）的节点、状态快照、步骤数与暂停提示。
 */
public record Checkpoint(String runId, WorkflowStatus status, String node,
                         Map<String, Object> state, String prompt, int steps, String error) {

    public Checkpoint {
        if (runId == null || runId.isBlank()) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        if (status == null) {
            throw new IllegalArgumentException("status 不能为空");
        }
        if (steps < 0) {
            throw new IllegalArgumentException("steps 不能为负数");
        }
        if ((status == WorkflowStatus.RUNNING || status == WorkflowStatus.WAITING_INPUT)
                && (node == null || node.isBlank())) {
            throw new IllegalArgumentException("进行中的断点必须包含待执行节点");
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        if (state != null) {
            for (Map.Entry<String, Object> entry : state.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) {
                    throw new IllegalArgumentException("断点 state 不能包含 null");
                }
                copy.put(entry.getKey(), entry.getValue());
            }
        }
        state = Collections.unmodifiableMap(copy);
    }
}
```

存储接口与内存实现：

```java
package com.example.agent.core.workflow;

import java.util.Optional;

/**
 * 断点存储：可替换为内存、本地文件、数据库等实现。
 */
public interface CheckpointStore {

    void save(Checkpoint checkpoint);

    Optional<Checkpoint> load(String runId);
}
```

```java
package com.example.agent.core.workflow;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 进程内断点存储；进程退出即丢失，适合单测与单进程演示。
 */
public final class InMemoryCheckpointStore implements CheckpointStore {

    private final ConcurrentMap<String, Checkpoint> checkpoints = new ConcurrentHashMap<>();

    @Override
    public void save(Checkpoint checkpoint) {
        Objects.requireNonNull(checkpoint, "checkpoint");
        checkpoints.put(checkpoint.runId(), checkpoint);
    }

    @Override
    public Optional<Checkpoint> load(String runId) {
        if (runId == null || runId.isBlank()) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        return Optional.ofNullable(checkpoints.get(runId));
    }
}
```

本地文件实现用 URL-safe Base64 编码文件名避免路径穿越，并先写临时文件再原子替换：

```java
package com.example.agent.core.workflow;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Base64;
import java.util.Objects;
import java.util.Optional;

/**
 * 本地 JSON 文件断点存储：每个 runId 一个文件，文件名使用 URL-safe Base64，避免路径穿越。
 * 先写临时文件再原子替换，降低进程崩溃时留下半个 JSON 的概率。
 */
public final class JsonFileCheckpointStore implements CheckpointStore {

    private final Path directory;
    private final ObjectMapper mapper;

    public JsonFileCheckpointStore(Path directory) {
        this(directory, new ObjectMapper());
    }

    JsonFileCheckpointStore(Path directory, ObjectMapper mapper) {
        this.directory = Objects.requireNonNull(directory, "directory");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    @Override
    public void save(Checkpoint checkpoint) {
        Objects.requireNonNull(checkpoint, "checkpoint");
        Path tmp = null;
        try {
            Files.createDirectories(directory);
            Path target = fileFor(checkpoint.runId());
            tmp = Files.createTempFile(directory, "checkpoint-", ".tmp");
            mapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), checkpoint);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new IllegalStateException("保存断点失败: " + e.getMessage(), e);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // 临时文件清理失败不覆盖原始异常
                }
            }
        }
    }

    @Override
    public Optional<Checkpoint> load(String runId) {
        if (runId == null || runId.isBlank()) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        Path file = fileFor(runId);
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(mapper.readValue(file.toFile(), Checkpoint.class));
        } catch (IOException e) {
            throw new IllegalStateException("读取断点失败: " + e.getMessage(), e);
        }
    }

    private Path fileFor(String runId) {
        String encoded = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(runId.getBytes(StandardCharsets.UTF_8));
        return directory.resolve(encoded + ".json");
    }
}
```

### 3.4 人工审批与工作流引擎

人工审批节点在状态中没有审批输入时暂停；`resume` 注入输入后会重跑该节点并继续：

```java
package com.example.agent.core.workflow;

import java.util.Objects;
import java.util.function.Function;

/**
 * 人工审批节点：state 中没有 decisionKey 时暂停并返回提示；
 * resume 注入 decisionKey 后重新执行本节点，把结果写入 resultKey 并继续。
 */
public final class HumanApprovalNode implements WorkflowNode {

    public static final String DEFAULT_DECISION_KEY = "approved";
    public static final String DEFAULT_RESULT_KEY = "approvalDecision";

    private final Function<WorkflowState, String> promptBuilder;
    private final String decisionKey;
    private final String resultKey;

    public HumanApprovalNode(String prompt) {
        this(state -> prompt);
    }

    public HumanApprovalNode(Function<WorkflowState, String> promptBuilder) {
        this(promptBuilder, DEFAULT_DECISION_KEY, DEFAULT_RESULT_KEY);
    }

    public HumanApprovalNode(Function<WorkflowState, String> promptBuilder,
                              String decisionKey, String resultKey) {
        if (decisionKey == null || decisionKey.isBlank()) {
            throw new IllegalArgumentException("decisionKey 不能为空");
        }
        if (resultKey == null || resultKey.isBlank()) {
            throw new IllegalArgumentException("resultKey 不能为空");
        }
        this.promptBuilder = Objects.requireNonNull(promptBuilder, "promptBuilder");
        this.decisionKey = decisionKey;
        this.resultKey = resultKey;
    }

    @Override
    public NodeResult execute(WorkflowState state) {
        if (!state.contains(decisionKey)) {
            String prompt = promptBuilder.apply(state);
            if (prompt == null || prompt.isBlank()) {
                throw new IllegalStateException("审批提示语不能为空");
            }
            return NodeResult.pause(prompt);
        }
        Boolean approved = state.getBoolean(decisionKey);
        if (approved == null) {
            throw new IllegalArgumentException("审批键 " + decisionKey + " 不能为空");
        }
        state.put(resultKey, approved ? "APPROVED" : "REJECTED");
        return NodeResult.continueNext();
    }
}
```

单次调用结果快照：

```java
package com.example.agent.core.workflow;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 一次工作流调用（start / resume）的结果快照。
 */
public record WorkflowRun(String runId, WorkflowStatus status, Map<String, Object> state,
                          String prompt, int steps, String error) {

    public WorkflowRun {
        if (runId == null || runId.isBlank()) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        if (status == null) {
            throw new IllegalArgumentException("status 不能为空");
        }
        if (steps < 0) {
            throw new IllegalArgumentException("steps 不能为负数");
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        if (state != null) {
            for (Map.Entry<String, Object> entry : state.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) {
                    throw new IllegalArgumentException("运行结果 state 不能包含 null");
                }
                copy.put(entry.getKey(), entry.getValue());
            }
        }
        state = Collections.unmodifiableMap(copy);
    }

    public boolean completed() {
        return status == WorkflowStatus.COMPLETED;
    }

    public boolean waitingInput() {
        return status == WorkflowStatus.WAITING_INPUT;
    }

    public boolean failed() {
        return status == WorkflowStatus.FAILED;
    }
}
```

引擎负责执行节点、路由、写断点、暂停、恢复和最大步数限制：

```java
package com.example.agent.core.workflow;

import java.util.Map;
import java.util.Objects;

/**
 * 工作流引擎：沿显式图执行节点，每个节点后写入断点；支持人工暂停与从断点恢复。
 *
 * <p>返回 WAITING_INPUT 时，checkpoint.node 是暂停的节点；resume 会把人工输入合并进 state，
 * 并重新执行该节点。返回 RUNNING 的断点用于进程中断后的续跑：从 checkpoint.node 开始继续执行。</p>
 */
public final class WorkflowEngine {

    private final WorkflowGraph graph;
    private final CheckpointStore store;
    private final int maxSteps;

    public WorkflowEngine(WorkflowGraph graph, CheckpointStore store, int maxSteps) {
        if (maxSteps < 1) {
            throw new IllegalArgumentException("maxSteps 必须 >= 1");
        }
        this.graph = Objects.requireNonNull(graph, "graph");
        this.store = Objects.requireNonNull(store, "store");
        this.maxSteps = maxSteps;
    }

    public WorkflowRun start(String runId, Map<String, Object> input) {
        if (runId == null || runId.isBlank()) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        if (store.load(runId).isPresent()) {
            throw new IllegalStateException("runId 已存在: " + runId);
        }
        return execute(runId, new WorkflowState(input), graph.startNode(), 0);
    }

    public WorkflowRun resume(String runId, Map<String, Object> input) {
        if (runId == null || runId.isBlank()) {
            throw new IllegalArgumentException("runId 不能为空");
        }
        Checkpoint checkpoint = store.load(runId)
                .orElseThrow(() -> new IllegalStateException("找不到断点: " + runId));
        if (checkpoint.status() == WorkflowStatus.COMPLETED
                || checkpoint.status() == WorkflowStatus.FAILED) {
            throw new IllegalStateException("任务已结束，无法恢复: " + checkpoint.status());
        }
        WorkflowState state = new WorkflowState(checkpoint.state());
        if (input != null) {
            input.forEach(state::put);
        }
        // WAITING_INPUT: 重跑暂停节点；RUNNING: checkpoint.node 是下一个待执行节点
        return execute(runId, state, checkpoint.node(), checkpoint.steps());
    }

    private WorkflowRun execute(String runId, WorkflowState state, String firstNode, int initialSteps) {
        String current = firstNode;
        int steps = initialSteps;
        while (true) {
            if (steps >= maxSteps) {
                return fail(runId, state, current, steps, "超过最大步数: " + maxSteps);
            }
            NodeResult result;
            try {
                result = graph.node(current).execute(state);
            } catch (RuntimeException e) {
                return fail(runId, state, current, steps,
                        "节点执行失败(" + current + "): " + e.getMessage());
            }
            steps++;

            if (result.type() == NodeResult.Type.PAUSE) {
                Checkpoint checkpoint = new Checkpoint(runId, WorkflowStatus.WAITING_INPUT,
                        current, state.snapshot(), result.prompt(), steps, null);
                store.save(checkpoint);
                return new WorkflowRun(runId, WorkflowStatus.WAITING_INPUT,
                        checkpoint.state(), result.prompt(), steps, null);
            }
            if (result.type() == NodeResult.Type.FINISH) {
                return complete(runId, state, steps);
            }

            String next;
            try {
                next = graph.next(current, state);
            } catch (RuntimeException e) {
                return fail(runId, state, current, steps, e.getMessage());
            }
            if (WorkflowGraph.END.equals(next)) {
                return complete(runId, state, steps);
            }
            if (!graph.hasNode(next)) {
                return fail(runId, state, next, steps, "未知路由节点: " + next);
            }

            store.save(new Checkpoint(runId, WorkflowStatus.RUNNING, next,
                    state.snapshot(), null, steps, null));
            current = next;
        }
    }

    private WorkflowRun complete(String runId, WorkflowState state, int steps) {
        Checkpoint checkpoint = new Checkpoint(runId, WorkflowStatus.COMPLETED, null,
                state.snapshot(), null, steps, null);
        store.save(checkpoint);
        return new WorkflowRun(runId, WorkflowStatus.COMPLETED,
                checkpoint.state(), null, steps, null);
    }

    private WorkflowRun fail(String runId, WorkflowState state, String node, int steps,
                             String error) {
        Checkpoint checkpoint = new Checkpoint(runId, WorkflowStatus.FAILED, node,
                state.snapshot(), null, steps, error);
        store.save(checkpoint);
        return new WorkflowRun(runId, WorkflowStatus.FAILED,
                checkpoint.state(), null, steps, error);
    }
}
```

### 3.5 退款审批示例

`RefundWorkflow` 把“确定性规则优先”的路径完整画出来：

```java
package com.example.agent.a06;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.workflow.HumanApprovalNode;
import com.example.agent.core.workflow.NodeResult;
import com.example.agent.core.workflow.WorkflowGraph;
import com.example.agent.core.workflow.WorkflowNode;
import com.example.agent.core.workflow.WorkflowState;

import java.util.List;
import java.util.Objects;

/**
 * 售后退款审批工作流：确定性规则优先，只有需要判断的中间路径才用 AI 摘要与人工审批。
 *
 * <pre>
 * validate ──invalid───────────────→ reject
 *    │valid
 *    ↓
 * ruleEvaluate ──days>7 / 已发货无凭证──→ reject
 *    ├──金额<=200 且未发货────────────→ autoApprove
 *    └──其他────────────────────────→ aiReview → humanApproval
 *                                                   ├── approved → refund
 *                                                   └── rejected → reject
 * </pre>
 */
public final class RefundWorkflow {

    public static final String NODE_VALIDATE = "validate";
    public static final String NODE_RULE_EVALUATE = "ruleEvaluate";
    public static final String NODE_AUTO_APPROVE = "autoApprove";
    public static final String NODE_AI_REVIEW = "aiReview";
    public static final String NODE_HUMAN_APPROVAL = "humanApproval";
    public static final String NODE_REFUND = "refund";
    public static final String NODE_REJECT = "reject";

    public static final String KEY_ORDER_ID = "orderId";
    public static final String KEY_AMOUNT_YUAN = "amountYuan";
    public static final String KEY_DAYS_SINCE_PAYMENT = "daysSincePayment";
    public static final String KEY_SHIPPED = "shipped";
    public static final String KEY_EVIDENCE_PROVIDED = "evidenceProvided";
    public static final String KEY_VALID = "valid";
    public static final String KEY_ROUTE = "route";
    public static final String KEY_REASON = "reason";
    public static final String KEY_DECISION = "decision";
    public static final String KEY_AI_SUMMARY = "aiSummary";
    public static final String KEY_APPROVED = "approved";
    public static final String KEY_APPROVAL_DECISION = "approvalDecision";

    public static final String ROUTE_AUTO_APPROVE = "AUTO_APPROVE";
    public static final String ROUTE_AI_REVIEW = "AI_REVIEW";
    public static final String ROUTE_REJECT = "REJECT";
    public static final String DECISION_APPROVED = "APPROVED";
    public static final String DECISION_REJECTED = "REJECTED";

    private RefundWorkflow() {
    }

    public static WorkflowGraph build(ChatModel model) {
        Objects.requireNonNull(model, "model");

        WorkflowNode validate = state -> {
            String orderId = state.getString(KEY_ORDER_ID);
            Integer amount = state.getInt(KEY_AMOUNT_YUAN);
            Integer days = state.getInt(KEY_DAYS_SINCE_PAYMENT);
            Boolean shipped = state.getBoolean(KEY_SHIPPED);
            Boolean evidence = state.getBoolean(KEY_EVIDENCE_PROVIDED);
            boolean valid = orderId != null && !orderId.isBlank()
                    && amount != null && amount > 0
                    && days != null && days >= 0
                    && shipped != null && evidence != null;
            state.put(KEY_VALID, valid);
            if (!valid) {
                state.put(KEY_REASON, "申请信息不完整或参数非法");
            }
            return NodeResult.continueNext();
        };

        WorkflowNode ruleEvaluate = state -> {
            int amount = state.getInt(KEY_AMOUNT_YUAN);
            int days = state.getInt(KEY_DAYS_SINCE_PAYMENT);
            boolean shipped = Boolean.TRUE.equals(state.getBoolean(KEY_SHIPPED));
            boolean evidence = Boolean.TRUE.equals(state.getBoolean(KEY_EVIDENCE_PROVIDED));
            if (days > 7 || (shipped && !evidence)) {
                state.put(KEY_ROUTE, ROUTE_REJECT);
                state.put(KEY_REASON, "超过 7 天，或已发货但未提供凭证，不满足退款条件");
            } else if (amount <= 200 && !shipped) {
                state.put(KEY_ROUTE, ROUTE_AUTO_APPROVE);
                state.put(KEY_REASON, "小额且未发货，规则自动通过");
            } else {
                state.put(KEY_ROUTE, ROUTE_AI_REVIEW);
                state.put(KEY_REASON, "需要 AI 摘要与人工审批");
            }
            return NodeResult.continueNext();
        };

        WorkflowNode autoApprove = state -> {
            state.put(KEY_DECISION, DECISION_APPROVED);
            return NodeResult.finish();
        };

        WorkflowNode aiReview = state -> {
            String input = "请为以下退款申请生成不超过 80 字的中文风险摘要，只依据给定信息，不做最终审批决定：\n"
                    + "订单：" + state.getString(KEY_ORDER_ID) + "\n"
                    + "金额：" + state.getInt(KEY_AMOUNT_YUAN) + " 元\n"
                    + "支付后：" + state.getInt(KEY_DAYS_SINCE_PAYMENT) + " 天\n"
                    + "是否已发货：" + state.getBoolean(KEY_SHIPPED) + "\n"
                    + "是否提供凭证：" + state.getBoolean(KEY_EVIDENCE_PROVIDED);
            ChatResponse response = model.chat(List.of(
                    Message.system("你是退款审核助手。只输出简短风险摘要，不做最终审批决定，不要编造政策。"),
                    Message.user(input)), List.of());
            String content = response.firstMessage().content();
            state.put(KEY_AI_SUMMARY, content == null ? "" : content.trim());
            return NodeResult.continueNext();
        };

        WorkflowNode humanApproval = new HumanApprovalNode(state ->
                "请审批订单 " + state.getString(KEY_ORDER_ID) + " 的退款 "
                        + state.getInt(KEY_AMOUNT_YUAN) + " 元。AI 摘要："
                        + state.getString(KEY_AI_SUMMARY));

        WorkflowNode refund = state -> {
            state.put(KEY_DECISION, DECISION_APPROVED);
            state.put(KEY_REASON, "人工审批通过，执行退款（示例为模拟动作，不实际打款）");
            return NodeResult.finish();
        };

        WorkflowNode reject = state -> {
            state.put(KEY_DECISION, DECISION_REJECTED);
            if (DECISION_REJECTED.equals(state.getString(KEY_APPROVAL_DECISION))) {
                state.put(KEY_REASON, "人工审批拒绝");
            } else if (state.getString(KEY_REASON) == null
                    || state.getString(KEY_REASON).isBlank()) {
                state.put(KEY_REASON, "不符合退款条件");
            }
            return NodeResult.finish();
        };

        return WorkflowGraph.builder()
                .start(NODE_VALIDATE)
                .node(NODE_VALIDATE, validate)
                .node(NODE_RULE_EVALUATE, ruleEvaluate)
                .node(NODE_AUTO_APPROVE, autoApprove)
                .node(NODE_AI_REVIEW, aiReview)
                .node(NODE_HUMAN_APPROVAL, humanApproval)
                .node(NODE_REFUND, refund)
                .node(NODE_REJECT, reject)
                .edge(NODE_VALIDATE, state -> Boolean.TRUE.equals(state.getBoolean(KEY_VALID))
                        ? NODE_RULE_EVALUATE : NODE_REJECT)
                .edge(NODE_RULE_EVALUATE, state -> switch (state.getString(KEY_ROUTE)) {
                    case ROUTE_AUTO_APPROVE -> NODE_AUTO_APPROVE;
                    case ROUTE_AI_REVIEW -> NODE_AI_REVIEW;
                    case ROUTE_REJECT -> NODE_REJECT;
                    default -> throw new IllegalStateException("未知路由: " + state.getString(KEY_ROUTE));
                })
                .edge(NODE_AI_REVIEW, NODE_HUMAN_APPROVAL)
                .edge(NODE_HUMAN_APPROVAL, state -> DECISION_APPROVED.equals(
                        state.getString(KEY_APPROVAL_DECISION)) ? NODE_REFUND : NODE_REJECT)
                .build();
    }
}
```

入口先跑两条不依赖模型的确定性路径；没有 Key 也能看到自动通过与规则拒绝；配置 Key 后再跑 AI 摘要 + 人工审批暂停 → 模拟批准 → 退款完成：

```java
package com.example.agent.a06;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.OpenAiCompatibleClient;
import com.example.agent.core.workflow.CheckpointStore;
import com.example.agent.core.workflow.JsonFileCheckpointStore;
import com.example.agent.core.workflow.WorkflowEngine;
import com.example.agent.core.workflow.WorkflowGraph;
import com.example.agent.core.workflow.WorkflowRun;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A6 入口：先用确定性路径展示规则自动通过/拒绝，再用 AI 摘要 + 人工审批展示暂停与恢复。
 * 未配置 LLM_API_KEY 时仍可运行确定性路径；AI 路径仅在提供 Key 时执行。
 */
public class Main {

    public static void main(String[] args) {
        String apiKey = System.getenv("LLM_API_KEY");
        boolean hasKey = apiKey != null && !apiKey.isBlank();
        ChatModel model = hasKey
                ? new OpenAiCompatibleClient(
                        envOrDefault("LLM_BASE_URL", "https://api.deepseek.com"),
                        apiKey,
                        envOrDefault("LLM_MODEL", "deepseek-chat"))
                : (messages, tools) -> {
                    throw new IllegalStateException("未配置 LLM_API_KEY，无法调用 AI 审核节点");
                };

        WorkflowGraph graph = RefundWorkflow.build(model);
        Path checkpointDir = Path.of("target", "workflow-checkpoints");
        CheckpointStore store = new JsonFileCheckpointStore(checkpointDir);
        WorkflowEngine engine = new WorkflowEngine(graph, store, 20);
        String prefix = "refund-" + UUID.randomUUID().toString().substring(0, 8);

        // 1) 128 元、支付后 2 天、未发货：规则自动通过，不调用模型
        Map<String, Object> lowInput = new LinkedHashMap<>();
        lowInput.put(RefundWorkflow.KEY_ORDER_ID, "ORD-LOW-001");
        lowInput.put(RefundWorkflow.KEY_AMOUNT_YUAN, 128);
        lowInput.put(RefundWorkflow.KEY_DAYS_SINCE_PAYMENT, 2);
        lowInput.put(RefundWorkflow.KEY_SHIPPED, false);
        lowInput.put(RefundWorkflow.KEY_EVIDENCE_PROVIDED, false);
        print("小额未发货（确定性路径）", engine.start(prefix + "-low", lowInput));

        // 2) 560 元、已发货、无凭证：规则拒绝，不调用模型
        Map<String, Object> rejectInput = new LinkedHashMap<>();
        rejectInput.put(RefundWorkflow.KEY_ORDER_ID, "ORD-REJ-001");
        rejectInput.put(RefundWorkflow.KEY_AMOUNT_YUAN, 560);
        rejectInput.put(RefundWorkflow.KEY_DAYS_SINCE_PAYMENT, 2);
        rejectInput.put(RefundWorkflow.KEY_SHIPPED, true);
        rejectInput.put(RefundWorkflow.KEY_EVIDENCE_PROVIDED, false);
        print("已发货无凭证（确定性拒绝）", engine.start(prefix + "-reject", rejectInput));

        if (!hasKey) {
            System.out.println("\n未配置 LLM_API_KEY：确定性路径已运行；跳过 AI 摘要 + 人工审批示例。");
            System.out.println("启用完整示例：LLM_API_KEY=sk-xxx mvn -q -DskipTests -pl a06-workflow -am package exec:java");
            return;
        }

        // 3) 880 元、已发货、有凭证：AI 摘要 → 人工审批暂停 → 模拟人工批准 → 退款完成
        Map<String, Object> highInput = new LinkedHashMap<>();
        highInput.put(RefundWorkflow.KEY_ORDER_ID, "ORD-HIGH-001");
        highInput.put(RefundWorkflow.KEY_AMOUNT_YUAN, 880);
        highInput.put(RefundWorkflow.KEY_DAYS_SINCE_PAYMENT, 3);
        highInput.put(RefundWorkflow.KEY_SHIPPED, true);
        highInput.put(RefundWorkflow.KEY_EVIDENCE_PROVIDED, true);
        String highRunId = prefix + "-high";
        WorkflowRun waiting = engine.start(highRunId, highInput);
        print("高金额已发货（等待人工审批）", waiting);
        if (!waiting.waitingInput()) {
            System.out.println("未进入等待审批状态，停止。error=" + waiting.error());
            return;
        }
        System.out.println("待人工输入 prompt：" + waiting.prompt());
        System.out.println("断点目录：" + checkpointDir.toAbsolutePath());

        // 演示中直接模拟外部审批系统提交的输入；生产中由接口/页面收到审批后再调用 resume
        WorkflowRun completed = engine.resume(highRunId, Map.of("approved", true, "comment", "同意退款"));
        print("人工审批通过后", completed);
    }

    private static void print(String title, WorkflowRun run) {
        System.out.println("\n=== " + title + " ===");
        System.out.println("runId=" + run.runId() + " status=" + run.status() + " steps=" + run.steps());
        System.out.println("state=" + run.state());
        if (run.prompt() != null) {
            System.out.println("prompt=" + run.prompt());
        }
        if (run.error() != null) {
            System.out.println("error=" + run.error());
        }
    }

    private static String envOrDefault(String key, String fallback) {
        String value = System.getenv(key);
        return (value == null || value.isBlank()) ? fallback : value;
    }
}
```

在仓库根目录运行：

```bash
# 离线跑全部单测
mvn -q -o test

# 不需要 Key：确定性路径（自动通过、规则拒绝）
mvn -q -DskipTests -pl a06-workflow -am package exec:java

# 配置 Key：额外运行 AI 摘要 + 人工审批暂停/恢复
export LLM_API_KEY=sk-xxx
mvn -q -DskipTests -pl a06-workflow -am package exec:java
```

---

## 四、核心机制走读

### 4.1 先问边界：能枚举吗？

示例的规则路径是最直接的说明：

- 参数不完整（订单号为空、金额 ≤ 0 等）→ `validate` 直接拒绝；
- 支付后超过 7 天，或已发货但无凭证 → `ruleEvaluate` 规则拒绝；
- 金额 ≤ 200 且未发货 → `autoApprove` 自动通过；
- 其余情况（高金额、已发货有凭证等）→ `aiReview` 生成摘要 → `humanApproval` 人工审批 → `refund` 或 `reject`。

前三条路径完全不调用模型。`RefundWorkflowTest` 专门用“一旦调用模型就计数/抛出”的假模型验证：自动通过、非法输入、规则拒绝三条路径都是 0 次模型调用。

**注意一个设计选择**：`aiReview` 只做摘要，不做最终决定。让模型输出“建议批准/拒绝”很容易被误当成权威结论；示例把决定权留在人工节点，AI 只是辅助信息。风险摘要也要求“只依据给定信息、不编造政策”。

### 4.2 退款审批路径

![退款审批工作流](06-工作流-vs-自主Agent-figs/fig2-refund-workflow.png)

示例的状态字段都是简单值：`orderId`、`amountYuan`、`daysSincePayment`、`shipped`、`evidenceProvided`，节点再写入 `valid`、`route`、`reason`、`aiSummary`、`decision`、`approvalDecision`。

路径设计要点：

- **规则顺序明确**：先校验，再规则；规则内先判断拒绝条件，再判断自动通过，最后才是 AI + 人工；
- **每个终点都写 `decision` 与 `reason`**：失败或拒绝不是“没回答”，而是有明确结论和原因的状态；
- **AI 节点是普通节点**：它也会抛异常；引擎捕获后把运行标记为 `FAILED`，不会悄悄跳过；
- **人工节点只负责等待与记录**：`HumanApprovalNode` 检查 `approved` 是否存在，没有就暂停，有就写 `approvalDecision` 并继续。

> 提示：图 3 是断点生命周期，图 2 是退款流程；两者合起来看，就是“确定性图 + 可暂停节点”。

### 4.3 断点：暂停与崩溃恢复

![断点与恢复](06-工作流-vs-自主Agent-figs/fig3-checkpoint-resume.png)

`WorkflowEngine` 的断点规则：

| 时刻 | 保存的 status | node 含义 | 恢复行为 |
|---|---|---|---|
| 节点完成后、继续执行下一个节点前 | `RUNNING` | 下一个待执行节点 | `resume` 从该节点继续，不重跑已完成节点 |
| 节点返回 `PAUSE` | `WAITING_INPUT` | 当前暂停节点（如 `humanApproval`） | `resume` 合并人工输入后**重跑该节点** |
| 正常完成/节点返回 `FINISH` | `COMPLETED` | `null` | 拒绝再次 `resume` |
| 节点异常/超过 `maxSteps`/未知路由 | `FAILED` | 出错节点或未知目标 | 拒绝再次 `resume` |

以高金额路径为例：

1. `validate`、`ruleEvaluate`、`aiReview` 完成，写 `RUNNING`（node=`humanApproval`，steps=3）；
2. `humanApproval` 返回 `PAUSE`，写 `WAITING_INPUT`（node=`humanApproval`，steps=4），返回提示；
3. `resume(runId, Map.of("approved", true))` 合并输入，重跑 `humanApproval`，路由到 `refund`；
4. `refund` 完成，写 `COMPLETED`，最终 steps=6。

这里 `steps` 统计的是**节点执行次数**：暂停节点在恢复时会被重新执行，所以计了两次。如果希望 `steps` 表示“完成节点数”，可以改为在 `PAUSE` 时不递增步骤数；但那样反复 `resume` 空输入又可能绕过最大步数保护。示例选择前者，配合 `maxSteps` 防止节点循环失控。

另一个细节是 `resume` 的权限与状态检查：`COMPLETED` / `FAILED` 的任务不能恢复；不存在的 `runId` 直接报错；重复 `start` 同一 `runId` 也会被拒绝，避免覆盖已有断点。

### 4.4 文件断点与跨进程恢复

`JsonFileCheckpointStore` 做了三件小事，但对演示“跨进程断点续跑”很关键：

- **文件名编码**：`refund/../订单-1` 这样的 `runId` 用 URL-safe Base64 编码后作为文件名，避免路径穿越和非法字符；
- **原子替换**：先在同目录写临时文件，再 `ATOMIC_MOVE` 替换目标；不支持原子移动时退化为普通替换；
- **Jackson 序列化 `Checkpoint` record**：状态里的简单字符串、数字、布尔、列表、Map 都能往返。

`RefundWorkflowTest.fileCheckpointSurvivesEngineRestart` 模拟了这个过程：第一个 `WorkflowEngine` 使用文件存储暂停；随后创建**新的存储实例和新的引擎实例**，从磁盘读取断点并恢复，不再调用模型，最终得到 `APPROVED`。不过这只是单机、单进程的演示——多实例共享同一目录仍会有并发覆盖问题，生产应换数据库/Redis 等带原子操作或版本号的存储。

---

## 五、工程化与踩坑（Java 视角）

### 5.1 状态与图设计

- `state` 只放 JSON 友好且必要的数据；不要把大对象、完整模型对话或密钥放进去；
- 建议给 state/checkpoint 加 `version` 字段，后续加字段时做向后兼容迁移；
- 节点读键统一用常量，避免字符串拼写错误（`RefundWorkflow` 的 `KEY_*` 常量）；
- 图构建时校验 start 存在、节点不重复、出边源存在；运行时校验未知目标节点，失败也落断点；
- 必须有最大步数，防止条件路由循环；示例默认 `maxSteps=20`，引擎测试里用 3 步验证超限；
- `WorkflowGraph` 的出边函数是确定性代码，但不要在路由函数里做耗时 I/O 或抛未处理异常。

### 5.2 幂等与“恰好一次”的幻觉

节点完成后才写下一个 `RUNNING` 断点，这意味着崩溃窗口仍然存在：

- 节点已经产生了副作用（如调用退款接口、发消息），但断点还没写入就崩溃 → 恢复时该节点会被再次执行；
- 因此节点应尽量设计成幂等，外部副作用要带幂等键、唯一约束或采用 outbox/事务消息；
- `HumanApprovalNode` 通过“检查状态中是否已有 `approved`”实现暂停/恢复的幂等；但审批动作真正的业务副作用（例如生成审批记录）也应有唯一键，避免重复写。

**工作流引擎只能保证“流程状态可恢复”，不能自动保证业务副作用的 exactly-once。**

### 5.3 人工审批

- `resume` 的调用方必须经过身份认证与授权：谁能审批这个 `runId`、金额是否在审批人权限内、订单归属哪个租户；
- 审批输入必须是严格类型（`approved` 只能是 Boolean）；示例的 `getBoolean` 对错类型会抛错；
- 审批提示 `prompt` 不要塞入不必要的敏感数据；审批页面应有完整的申请信息与审计字段；
- 审批应设置超时/过期策略；过期后自动关闭或提醒，而不是永久停在 `WAITING_INPUT`；
- 审批绑定具体快照：保存申请版本、金额与状态摘要，避免审批人对旧信息点“同意”，系统却按新数据执行；
- 并发 `resume`：示例没有锁/版本号，两个请求同时恢复可能重复执行节点；生产必须在存储层做条件更新、任务锁或幂等控制。

### 5.4 文件、存储与安全

- 示例 JSON 文件是明文；真实业务会包含个人信息、金额与审批意见，需加密、访问控制、保留期限与审计；
- 临时目录/路径不要由用户直接控制；示例对 `runId` 做 Base64 编码正是为此；
- 读取损坏 JSON 会抛出异常；生产中应告警并保留损坏文件，避免静默当成“没有断点”导致重复执行；
- 文件存储适合单机演示/原型；分布式部署需共享数据库与事务，或专门的工作流引擎（A11 对照框架实现）；
- 不要因为“工作流有断点”就忽略日志与指标：至少记录 `runId`、节点名、状态转移、耗时、失败原因、审批人。

### 5.5 测试与验收

A6 新增 15 个离线用例（agent-core 9 + a06 6），覆盖：

- `WorkflowGraphTest`：图构建校验、出边/未知节点；
- `WorkflowEngineTest`：条件路由与完成断点、人工暂停/恢复、从 `RUNNING` 断点续跑、最大步数、坏 `runId`/节点异常；
- `JsonFileCheckpointStoreTest`：跨实例保存加载、文件名安全编码、缺失/损坏文件；
- `RefundWorkflowTest`：自动通过、参数校验拒绝、规则拒绝、高金额暂停并批准、人工拒绝、文件断点跨引擎恢复。

`mvn -q -o test` 当前共 78 个测试全部通过（agent-core 64 + a01 1 + a02 3 + a03 1 + a04 2 + a05 1 + a06 6）。

无 Key 运行 `a06-workflow` 的 `exec:java` 会**正常结束（退出码 0）**并打印两条确定性路径结果，然后提示跳过 AI + 人工路径——这是本篇“确定性优先”的直接体现，与前面需要 Key 的示例不同。

### 5.6 常见坑速查

| 坑 | 现象 | 解法 |
|---|---|---|
| 全部交给模型 | 退款结论不一致、成本高、难审计 | 结构化字段走规则，AI 只做需要理解的局部 |
| 全部写 if/else | 节点一多就无法暂停/恢复/复用 | 显式图 + 断点；简单线性流程不必上引擎 |
| 断点状态塞大对象 | JSON 膨胀、迁移困难、泄露隐私 | 只存简单字段；引用外部数据 ID |
| 暂停节点恢复时重复产生副作用 | 重复创建退款/通知 | 节点幂等 + 业务唯一键/outbox |
| 两个审批同时提交 | 状态覆盖、节点重复执行 | 存储层版本号/乐观锁/任务锁 |
| 未知路由/死循环 | 进程卡死或 key 缺失 | maxSteps + 显式失败断点 + 路由校验 |
| 文件断点文件名直接用 runId | 路径穿越/非法字符 | Base64 或哈希文件名 + 固定目录 |
| 审批人无权限也能 resume | 越权审批 | 认证授权 + 租户/金额/角色校验 + 审计 |
| 损坏断点被当成不存在 | 任务被重新执行 | 抛错告警，保留现场，人工处理 |
| 以为断点保证恰好一次 | 崩溃后副作用重复 | 明确至少一次语义 + 幂等设计 |

---

## 六、设计取舍与横向对比

| 方案 | 优点 | 代价 | 适用 |
|---|---|---|---|
| 普通方法 + if/else | 最简单、零依赖 | 无断点/恢复/人工节点，分支多会乱 | 短小、同步、无需暂停的流程 |
| 手写图引擎（A6） | 机制透明、依赖少、可按业务裁剪 | 并发、持久化、重试、可观测性要自己补 | 教学、中小型内部流程、定制需求强 |
| LangGraph4j / Spring AI Alibaba Graph | 图/状态/断点/人工中断等概念齐全，支持流式与可视化 | 学习成本、版本与生态绑定、需理解其状态模型 | 复杂 Agent 工作流、团队统一编排（A11 详对比） |
| 专业 BPM/工作流引擎 | 审批、定时、补偿、权限成熟 | 较重，与 AI 节点整合需适配 | 企业级审批流、合规流程 |

概念映射（便于之后看框架文档）：

- `WorkflowGraph` 的节点 ≈ 图里的 node；
- 出边函数 ≈ conditional edge；
- `NodeResult.pause` + `WAITING_INPUT` ≈ 中断（interrupt）等待人工输入；
- `Checkpoint` / `CheckpointStore` ≈ checkpointer / saver；
- `resume(runId, input)` ≈ 线程/图恢复执行。

几个取舍点：

- **节点粒度**：示例把“金额规则”全放在 `ruleEvaluate` 一个节点里；如果规则经常变化或需要分别审计，应拆分节点或抽成规则表；
- **AI 在决策链的位置**：示例只让 AI 生成摘要，不直接决定金额；如果业务允许 AI 自动决定，也必须加置信度/金额阈值与抽检；
- **人工节点同步等还是异步**：示例立即返回 `WAITING_INPUT`，让外部 `resume`，不占用线程；不要在节点里 `sleep` 等人；
- **存储选择**：教学用 JSON 文件最简单；一旦多实例、高并发、需要审计查询，就应换共享存储。

---

## 七、动手练习与评估

### 练习 1：调整规则阈值

把自动通过额度从 200 改成 500，并补 `RefundWorkflowTest`：300 元未发货应自动通过；300 元已发货有凭证仍走 AI + 人工。观察图结构是否还清晰；如果规则越来越多，考虑把规则抽成配置或独立服务。

### 练习 2：给审批加超时/过期

在 `state` 记录申请时间（或注入一个 `Clock` 便于测试），`resume` 时判断是否超过 24 小时；超时则自动拒绝并写明原因。不要把时间直接写死在节点里，否则单测不稳定。

### 练习 3：并发 resume 保护

为 `Checkpoint` 增加 `version` 字段；`save` 时检查版本，只有版本匹配才能更新（比较并交换）。写一个并发测试模拟两次 `resume`，断言只有一次生效，另一次因版本冲突失败。

### 练习 4：状态版本迁移

给 `Checkpoint` 增加 schema `version=2`，假设旧断点没有 `evidenceProvided` 字段，恢复时补默认值或拒绝旧版本并提示重新发起。思考：为什么不能简单地把 `null` 当作 `false`？

### 练习 5：真实/离线运行

```bash
# 离线确定性路径（无需 Key）
mvn -q -DskipTests -pl a06-workflow -am package exec:java

# 有 Key：AI 摘要 + 人工审批暂停并自动模拟批准
export LLM_API_KEY=sk-xxx
mvn -q -DskipTests -pl a06-workflow -am package exec:java
```

观察输出的 `status`、`steps`、`state` 和断点文件；再手动把断点 JSON 打开（不要改成含敏感信息），理解 `node`、`state`、`prompt` 分别对应什么。

### 验收清单

- [ ] `mvn -q -o test` 全部通过（当前 78 个）
- [ ] 确定性路径（自动通过、参数校验拒绝、规则拒绝）不触发模型调用
- [ ] 高金额路径进入 `WAITING_INPUT`，提示包含订单号、金额与 AI 摘要
- [ ] `resume(approved=true/false)` 分别到达 `refund` / `reject`，并写 `decision`
- [ ] `COMPLETED` / `FAILED` 状态拒绝再次恢复；重复 `runId` 拒绝启动
- [ ] 新建引擎实例可以从文件断点恢复，且不重复调用已完成的 AI 节点
- [ ] 超过 `maxSteps` 或节点异常时写入 `FAILED` 断点并返回错误
- [ ] 无 Key 时运行 `a06-workflow` 正常结束并只跑确定性路径

### 评估思路

工作流类系统的评估更偏业务确定性：

- **路径正确率**：给定输入，是否路由到正确节点并得到正确 `decision`；
- **确定性占比**：可被规则处理的请求比例越高，成本与延迟越可控；
- **人工介入率与等待时长**：审批队列压力、超时比例；
- **恢复成功率**：暂停/崩溃后从断点恢复且无重复副作用的比例；
- **审计完整性**：每个决策是否都有输入、规则/摘要、审批人、原因与时间；
- **安全事件数**：越权审批、状态篡改、跨租户读取应为 0。

---

## 八、写在最后

A6 的结论可以压缩成三句话：

- **确定性优先**：结构化的规则与校验交给代码；AI 只处理需要理解自然语言的节点；
- **显式图与状态**：节点、路由、状态和断点都可见，失败与拒绝都留下明确原因；
- **可暂停、可恢复**：人工审批通过 `WAITING_INPUT` 与 `resume` 完成；崩溃靠 `RUNNING` 断点续跑；同时清楚它只提供至少一次执行，业务副作用仍需幂等。

下一篇进入多 Agent：当任务需要多个角色分工、交接与协作时，Supervisor / Handoff、角色隔离与消息协议、A2A，以及失败传播、成本与调试怎么做。

> 下一篇：**A7 · 多 Agent 系统：分工、协作与代价**
>
> 系列总纲：[`00-系列总纲.md`](./00-系列总纲.md)
