# Agent 开发实战 ①/13 · 一个 Agent 的本质：模型 + 工具 + 循环

**Agent 不是框架，也不是“会聊天的模型”。它是一个 while 循环：让模型决定下一步动作，把工具结果喂回去，直到模型说“答完了”。**

> **系列说明**
>
> 「Java Agent 开发实战」第 1 篇（共 13 篇，核心篇）。本系列面向有 Java 后端经验、想把 Agent 真正跑起来的开发者：先从零手写，再引入框架。
>
> **代码基线**：JDK 17（本地 17.0.7）· Maven 3.9.9 · Jackson 2.19.2 · JUnit 5.9.3 · WireMock 2.33.2
>
> **模型协议**：OpenAI 兼容 Chat Completions，默认 DeepSeek（`https://api.deepseek.com` / `deepseek-chat`）
>
> **示例工程**：`demos/a01-minimal-agent`，共享核心在 `demos/agent-core`；GitHub 源码：[java-agent-demos / a01-minimal-agent](https://github.com/kennethfan/java-agent-demos/tree/main/a01-minimal-agent)
>
> **本篇目标**：读完能自己写出一个不依赖框架、能调工具、能正确终止的 Java Agent，并用单测验证它。

![Agent 最小闭环](01-Agent的本质-figs/fig1-agent-loop.png)

---

## 一、先说人话：Agent 到底多了什么

假设需求是：“现在几点？顺便帮我把 17 + 25 算出来。”

普通 Java 程序会这样写：调用 `LocalDateTime.now()`，再调用 `calc.add(17, 25)`，最后拼字符串返回。每一步都是你写死的，稳定、便宜、可控。

直接调一次大模型，也能“算出” 42，但它**不知道现在几点**——模型只有文本输入输出，它没有时钟、没有数据库、没有文件系统，知识还有截止日期。你问它时间，它只能猜。

Agent 把这两者接起来：

1. 把用户问题发给模型；
2. 模型说：“我需要调用 `current_time` 和 `add` 两个工具”；
3. 你的 Java 程序**真正执行**这两个工具，把结果回填给模型；
4. 模型看到结果后，给出最终回答。

一句话：**Agent = 模型（决策）+ 工具（动作）+ 循环（反馈）**。如果非要说“状态”在哪，就在那条不断增长的 `messages` 列表里。

拿这个例子说，一次完整运行可能是这样：模型先调用 `current_time` 拿到时间，再调用 `add` 拿到 42，最后把两者组织成自然语言回答。注意，调用哪个工具、先调哪个、要不要继续，都不是 Java 里的 if/else 写死的，而是模型在每一轮根据当前 messages 决定的。这就是它与“带函数的聊天机器人”的本质差别。

这不是新物种，更像一种**控制流反转**：以前是程序员决定下一步；现在是模型在循环里决定下一步，而程序员负责给模型一套可调用的工具和一套不可逾越的边界。

有人会问：那用固定流程 if/else 再加几个函数不行吗？行，而且大多数业务系统就该那样做。Agent 适合的是**步骤不固定、需要根据中间结果动态决定下一步**的任务。这个“自主性 vs 确定性”的边界，我们放到 A6 细讲；本篇先把循环本身写明白。

另外说明一下范围：本系列讨论的是 **LLM-based Agent**（大模型驱动的智能体），不是强化学习里的 agent，也不是“自动运行脚本的软件代理”。

---

## 二、背景与问题定义：模型只是一个无状态的文本函数

从 API 角度看，Chat Completions 是一个无状态函数：

![代码 1](01-Agent的本质-figs/code-1.png)

它不记得上一轮对话，不能保存文件，不能执行 shell，不能查数据库。所谓“记忆”，是你每次把历史消息重新发过去；所谓“使用工具”，也没有魔法——协议只规定了两件事：

- 请求里带上 `tools` 数组，每个工具包含 `name`、`description` 和 JSON Schema 形式的 `parameters`；
- 模型如果决定调用工具，就在响应里返回 `tool_calls`，包含 `id`、`name` 和参数 JSON 字符串。

这里要再强调一次：Function Calling 不是让模型执行代码。它只是模型输出了一段结构化的“调用申请”；如果本地没有注册对应工具、参数不合法、权限不足，都不会执行。很多安全事件里说“模型越权执行了命令”，真实情况是调用方把命令执行工具开放给了模型却没做权限控制。A9 会把这条边界展开。

**真正执行工具的是你的 Java 代码，不是模型。** 模型只负责“提议调用”，所以安全、权限、幂等、超时、重试，全都落在你这边。

那么一个最小 Agent 循环必须回答三个问题：

| 问题 | 本系列的答案（A1 先给最小版） |
|---|---|
| 什么时候继续、什么时候停？ | 响应的 `tool_calls` 为空就停；另设 `maxSteps` 硬上限 |
| 工具失败怎么办？ | 捕获异常，把错误文本回填给模型，让它重试或换路 |
| 怎么防止上下文和费用失控？ | 限制步数、限制工具结果长度；裁剪与摘要到 A3 / A10 展开 |

为什么建议先手写？因为框架会把循环藏起来。Spring AI、LangChain4j 都能几行代码搭出 Agent，但线上真正难排查的是：“模型为什么没调用工具”“为什么一直循环”“工具异常为什么整条链挂了”。这些问题的答案都在下面那段几十行的循环里。A11 我们会做框架对照，现在先自己写一遍。

---

## 三、最小可运行工程

> **本篇源码（GitHub）**：[java-agent-demos / a01-minimal-agent](https://github.com/kennethfan/java-agent-demos/tree/main/a01-minimal-agent) · 共享核心：[agent-core](https://github.com/kennethfan/java-agent-demos/tree/main/agent-core)

示例在 `java-agent-series/demos/`，单仓多模块：

![代码 2](01-Agent的本质-figs/code-2.png)

依赖很少：Jackson 解析/序列化 JSON，JDK 17 自带的 `HttpClient` 发请求，测试用 JUnit 5 + WireMock。没有 Spring，也没有 Agent 框架。

### 3.1 三个 POM

聚合 POM 统一管理模块、版本和插件：

![代码 3](01-Agent的本质-figs/code-3.png)

`agent-core` 只依赖 Jackson，测试加 JUnit 和 WireMock（这个模块的所有工具、消息模型都被后续篇目复用）：

![代码 4](01-Agent的本质-figs/code-4.png)

`a01-minimal-agent` 依赖 `agent-core`，并配置 `exec:java` 的入口类：

![代码 5](01-Agent的本质-figs/code-5.png)

注意父 POM 默认把 `exec:java` 的 `skip` 设为 `true`，只有篇目模块覆盖为 `false`。这样在 `demos/` 下执行一条命令时，只有 `a01-minimal-agent` 的 `Main` 会被启动。

### 3.2 消息模型：先把协议字段对齐

协议里我们有四种角色的消息。用 Java record 表达，字段名和 JSON 对齐：

![代码 6](01-Agent的本质-figs/code-6.png)

两个细节值得注意：

- `tool_call_id` 只在 `role=tool` 的消息里出现，必须和模型返回的 `id` 完全一致；
- 当模型请求调用工具时，`content` 往往是 `null`。回填给下一轮请求前，我在紧凑构造器里把这种 assistant 消息的 `content` 规范成空字符串，兼容更多厂商实现。

工具调用和响应体的模型：

![代码 7](01-Agent的本质-figs/code-7.png)

![代码 8](01-Agent的本质-figs/code-8.png)

![代码 9](01-Agent的本质-figs/code-9.png)

### 3.3 模型调用：JDK HttpClient 就够了

抽象出 `ChatModel` 接口，让循环不关心背后是哪家厂商：

![代码 10](01-Agent的本质-figs/code-10.png)

实现类只做四件事：拼 JSON、POST `/chat/completions`、检查 HTTP 状态、反序列化。超时设为连接 10 秒、请求 120 秒；非 2xx 时把状态码和截断后的响应体抛成 `LlmException`：

![代码 11](01-Agent的本质-figs/code-11.png)

Key 从哪里来？`Main` 只读环境变量 `LLM_API_KEY`，`LLM_BASE_URL` 和 `LLM_MODEL` 有默认值。**代码里没有任何硬编码 Key**，`.env` 也不提交。

### 3.4 工具：把“能做的一件事”封装起来

工具接口很直白：名字、说明、参数 Schema、执行方法。

![代码 12](01-Agent的本质-figs/code-12.png)

`ToolRegistry` 负责三件容易出错的事：

1. 把注册的 Java 工具转成发给模型的 `tools` 数组；
2. 解析模型传来的 `arguments`（它是**字符串里包着 JSON**，要二次解析）；
3. **任何工具异常都转成 `ERROR: ...` 文本**，让模型看到失败并决定下一步，而不是让整个循环崩掉。同时限制结果长度，避免把超长的工具输出塞回上下文。

![代码 13](01-Agent的本质-figs/code-13.png)

### 3.5 Agent 核心：二十几行的循环

循环的骨架如下，真正“Agent”的部分全在这里：

![代码 14](01-Agent的本质-figs/code-14.png)

![代码 15](01-Agent的本质-figs/code-15.png)

这段代码值得逐行对照：

- 初始 messages = system + user；
- 每轮把「全部历史消息 + 工具声明」发给模型；
- 模型返回 assistant 消息后**先原样追加到 messages**（包含 `tool_calls`），再执行工具；
- 每个工具结果作为一条 `role=tool` 的消息追加，携带对应的 `tool_call_id`；
- 如果响应里没有 `tool_calls`，当前 assistant 的 `content` 就是最终答案；
- 循环达到 `maxSteps` 仍未结束，返回 `stoppedByLimit=true`，而不是无限转下去。

### 3.6 两个工具和入口

![代码 16](01-Agent的本质-figs/code-16.png)

![代码 17](01-Agent的本质-figs/code-17.png)

入口把工具、客户端和系统提示组装起来：

![代码 18](01-Agent的本质-figs/code-18.png)

在 `demos/` 目录下执行即可看到效果：

![代码 19](01-Agent的本质-figs/code-19.png)

默认接 DeepSeek；可选改动 `LLM_BASE_URL`、`LLM_MODEL` 即可切到其它 OpenAI 兼容服务。

---

## 四、核心机制走读：五条消息讲清一次工具调用

以“帮我算 17 + 25”为例，看协议层到底发生了什么。第一轮请求里，`tools` 字段长这样（简化示意）：

![代码 20](01-Agent的本质-figs/code-20.png)

模型返回的 assistant 消息（注意 `content` 为空，`tool_calls` 里是字符串化的参数）：

![代码 21](01-Agent的本质-figs/code-21.png)

Java 侧执行 `add.execute({"a":17,"b":25})`，拿到字符串 `"42"`，追加一条 tool 消息：

![代码 22](01-Agent的本质-figs/code-22.png)

下一轮请求的 messages 就变成：

![代码 23](01-Agent的本质-figs/code-23.png)

模型看到 tool 结果后，再返回最终 assistant 消息：

![代码 24](01-Agent的本质-figs/code-24.png)

这时候 `tool_calls` 为空，循环结束。图 2 把这条消息链画成了时序：

![消息序列](01-Agent的本质-figs/fig2-message-sequence.png)

### 4.1 三个必须记住的协议细节

**第一，assistant 的 tool_calls 消息不能省。** 下一轮请求必须包含“模型曾经请求了什么”，否则 tool 消息没有对应 ID 可引用，服务端会报错，模型也会困惑。

**第二，tool_call_id 必须一一对应。** 模型可能在一轮里返回多个 tool_calls（例如同时问时间和算加法），你的循环要逐个执行并逐个回填，每个 tool 消息带自己的 ID。本系列的 `Agent` 用一个 for 循环处理了这种情况。

**第三，工具结果统一当字符串。** 协议里 tool 消息的 `content` 是文本。业务结果即使 JSON，也序列化成字符串再回填；同时要截断过长结果，否则下一轮请求可能直接超上下文。

### 4.2 终止条件远不止“没有 tool_calls”

本系列的最小实现用两条终止路径：没有 `tool_calls` 就结束；超过 `maxSteps` 就带 `stoppedByLimit` 返回。生产里还要看 `finish_reason`：

- `stop`：模型正常结束；
- `tool_calls`：模型请求调用工具；
- `length`：输出达到 token 上限被截断，此时就算没有 `tool_calls`，也不该把半截答案当成功。

另外，工具失败时循环并不停止，而是把 `ERROR: ...` 作为 tool 消息喂回去，让模型自己决定重试、换工具还是向用户说明。这个“错误是消息，不是异常”的设计，是 Agent 能自我纠错的前提。

![终止与错误路径](01-Agent的本质-figs/fig3-stop-paths.png)

但要注意边界：**只有幂等、低风险、可重试的工具才适合让模型自动重试**。涉及转账、删除文件、发消息这类有副作用的工具，必须有权限审批和幂等键，不能靠提示词约束。那部分在 A2 和 A9 展开。

### 4.3 并行工具调用

协议允许一轮响应带多个 `tool_calls`。比如一次提问“现在几点，再算 17 + 25”，模型可能在同一条 assistant 消息里给出两个调用：`current_time`（无参数）和 `add`（a=17, b=25）。正确的处理顺序是：

1. 先把这条 assistant 消息追加进 messages；
2. 逐个执行工具，每个结果追加一条 `role=tool` 消息，`tool_call_id` 分别对应两个调用的 id；
3. 下一次模型调用会一次看到两个工具结果，再决定继续调用还是给出最终回答。

本篇的 for 循环天然支持这种情况，但有两个提醒：工具之间如果有依赖，模型通常会分两轮调用；如果选择并发执行，也别“无脑 parallelStream”，涉及共享状态、限流、权限审批的工具要串行或加锁。并行调用、幂等与副作用分级是 A2 的内容。

---

## 五、工程化与踩坑（Java 视角）

### 5.1 超时与异常

- `HttpClient` 的连接超时和请求超时都要设；不设超时，一个慢请求可能挂住整个业务线程；
- 非 2xx 的错误体要截断后再拼到异常里，既保留诊断信息，又避免日志爆炸；
- 捕获 `InterruptedException` 后要恢复中断标记（`Thread.currentThread().interrupt()`）；
- 工具异常不应该冒泡终止循环，统一转成模型可见的错误文本；但**模型调用本身的异常**（如 401、网络断开）应该显式往上抛，让调用方决定重试还是降级。

### 5.2 Jackson 与协议兼容性

- 模型响应会带很多我们不需要的字段，所有响应 record 都加 `@JsonIgnoreProperties(ignoreUnknown = true)`；
- 兼容实现可能把 `tool_calls[].type` 省略或返回 `null`，`ToolCall` 紧凑构造器兜底为 `"function"`；
- 模型请求工具时 `content` 常为 `null`，回填前规范成 `""`；
- `arguments` 是**字符串化的 JSON**，不要直接把字符串当 JsonNode 用，先 `readTree`；
- `baseUrl` 拼接要处理尾部斜杠，也要允许用户直接传完整的 `/chat/completions` 地址。

### 5.3 上下文与成本

每多一轮循环，就要把全部历史消息再发一次。步数越多，token 成本和延迟越高；工具结果越长，上下文膨胀越快。A1 做了两件最小的防护：`maxSteps` 与工具结果 8000 字符截断。更完整的上下文裁剪、摘要、长期记忆在 A3；成本、流式、模型路由在 A10。

### 5.4 测试怎么做到离线可复现

真实模型有随机性，单测不能依赖它。本示例用两种替身：

- **脚本化 `ChatModel`**：按顺序吐出预设响应，专门验证循环逻辑（`AgentLoopTest`、`MinimalAgentTest`）；
- **WireMock**：模拟 `/chat/completions`，验证请求头、请求体字段和响应解析（`OpenAiCompatibleClientTest`）。

`MinimalAgentTest` 的完整代码：

![代码 25](01-Agent的本质-figs/code-25.png)

跑 `mvn -q -o test`，你会看到 11 个测试全部通过，全程不访问网络、不需要 Key。这也是本篇最重要的验收标准之一。

### 5.5 常见坑速查

| 坑 | 现象 | 解法 |
|---|---|---|
| 忘了把 assistant 的 tool_calls 消息追加回上下文 | 下一轮报 tool_call_id 无对应、或模型重复调用 | 先追加 assistant 消息，再追加 tool 消息 |
| `tool_call_id` 对不上 | 接口报 400 / 模型忽略工具结果 | 用模型返回的 id 原样回填 |
| 把 `tool_calls` 当普通文本 | 模型永远不调用工具 | 按协议字段解析 |
| 工具异常直接抛出 | 一次工具失败整条链挂掉 | 转成错误文本回填，内部记日志 |
| 没有步数上限 | 模型反复调工具，费用失控 | `maxSteps` 硬上限 + 可观测告警 |
| 硬编码 API Key | 泄露 | 只读环境变量，不提交 `.env` |
| 用 `SecurityManager` 做沙箱 | JDK 17 已废弃、后续移除 | 进程/容器隔离 + 权限最小化（A9） |

---

## 六、设计取舍与横向对比

### 6.1 手写 loop vs 框架

| 维度 | 手写（本篇） | Spring AI / LangChain4j 等框架（A11） |
|---|---|---|
| 依赖 | JDK HttpClient + Jackson | 增加框架及其传递依赖 |
| 可控性 | 每一轮消息、每次工具调用都能断点 | 抽象层多，排查需读框架源码 |
| 开发效率 | 工具需手写 Schema 与注册 | 注解/自动 Schema、重试、观测更省事 |
| 多模型适配 | 自己处理各家兼容差异 | 框架统一接口 |
| 适合场景 | 学习原理、强定制、轻量场景 | 业务快速落地、团队协作、需要生态组件 |

本系列不是反对框架，而是认为**框架应该建立在你理解循环之后**。A11 我们会用同一任务对比 Spring AI、LangChain4j、openai-java 等实现，并讨论迁移边界。

### 6.2 单次调用 vs 固定工作流 vs Agent 循环

| 形态 | 适用任务 | 可靠性 | 成本 | 可观测性 |
|---|---|---|---|---|
| 单次 LLM 调用 | 文本生成、分类、抽取 | 高 | 低 | 简单 |
| 固定工作流（代码写死步骤） | 流程稳定、规则明确的业务 | 很高 | 可控 | 最好 |
| Agent 循环 | 开放问题、需要多步试错/查外部数据 | 依赖工具与护栏 | 较高（多轮调用） | 需要轨迹日志 |

选型原则很简单：**能用确定性代码解决的，就不要交给模型自主决策**。Agent 的价值在于处理“下一步是什么事先说不清”的任务；它的代价是成本、不确定性和安全面都扩大了。这个取舍会在 A6 用状态机/图编排再展开。

### 6.3 为什么不用“让模型直接输出完整计划 JSON”？

那本质上是 Plan-and-Execute 的一种形态：模型一次输出步骤列表，代码顺序执行。它更可控，但遇到中间结果变化不能动态调整。ReAct 式的 loop（本篇）每一步都基于最新观察重新决策，灵活但调用次数多。两者不是对立，A5 会把它们放在一起比较，并给出混合方案。

### 6.4 四条不变式

把本篇收敛成四条不变式，后面所有篇目都建立在这四条上：

1. 一轮工具调用由一条 assistant 消息承载；所有 `tool_calls` 都在这条消息里。
2. 每个 `tool_calls` 必须有且只有一条对应的 tool 消息回填，`tool_call_id` 一致。
3. 循环只在模型不再请求工具、或触发步数上限时结束。
4. 工具错误变成模型可见的文本；模型本身不可用或协议错误则向上抛出。

记住这四条，即使以后换成 Spring AI 或 LangChain4j，你也能一眼看出框架在哪一层替你做了循环、哪一层还暴露给你。

---

## 七、动手练习与评估

### 练习 1：加一个乘法工具

仿照 `AddTool` 实现 `MultiplyTool`（工具名 `multiply`，参数 `a`、`b`，返回乘积），注册进 `Main`，并补一个脚本化模型单测：第一轮返回 `multiply(123, 456)`，第二轮返回最终答案，断言 tool 消息内容为 `"56088"`。

### 练习 2：验证步数上限

写一个测试：让脚本化模型每一轮都返回 `tool_calls`，把 `maxSteps` 设为 3，断言：

- `stoppedByLimit()` 为 `true`；
- `answer()` 为 `null`；
- `steps()` 等于 3；
- `transcript()` 的最后一条是 tool 消息而不是 assistant 消息。

### 练习 3：断言请求体

用 WireMock 写一个测试，调用 `OpenAiCompatibleClient.chat()` 两次（或直接构造第二次请求的 messages），验证请求体里：

- `tools[0].function.name` 等于 `add`；
- 第二轮包含 `"role":"tool"` 与 `"tool_call_id":"call_1"`；
- 请求头 `Authorization` 为 `Bearer test-key`。

### 练习 4：真实跑一次

设置 `LLM_API_KEY` 后运行：

![代码 26](01-Agent的本质-figs/code-26.png)

观察模型是否调用了 `current_time` 和 `add`，以及最终回答是否基于工具结果。

### 验收清单

- [ ] `mvn -q -o test` 全部通过（core 10 + a01 1）
- [ ] 源码、脚本、配置文件里没有硬编码 Key
- [ ] 未知工具、非法参数、工具异常都不会让循环崩溃
- [ ] 超过 `maxSteps` 返回 `stoppedByLimit=true`，不会死循环
- [ ] 真实调用时，模型先请求工具，再基于工具结果回答

### 评估思路

这次评测分两层：循环逻辑用确定性单测覆盖（脚本化模型），真实模型则关注任务成功率、平均步数、token 消耗和错误类别。系统的 Evals、轨迹评估与 LLM-as-judge 会在 A8 展开；现在先建立“离线和在线分开验证”的意识。

---

## 八、写在最后

把 Agent 还原到最朴素的样子：**一个模型、一组工具、一个 while 循环，加上一条不断增长的消息列表**。协议只多了一个“工具声明”和“工具调用/结果回填”的约定；工程上真正花时间的，是终止条件、错误处理、上下文和权限边界。

本篇写的是最小闭环，下一篇我们往工具系统里挖：如何写好工具描述让模型选对、参数校验与错误语义、并行调用、幂等与副作用分级，以及 MCP 的初步认识。

> 下一篇：**A2 · Function Calling 与工具系统**
>
> 系列总纲：[`00-系列总纲.md`](./00-系列总纲.md)
