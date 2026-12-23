# Java Agent 开发实战 · 示例工程

配套系列《Java Agent 开发实战》第 1 篇。本仓库是单仓多模块 Maven 工程，公共能力放 `agent-core`，每篇一个独立示例模块。

GitHub 仓库：<https://github.com/kennethfan/java-agent-demos>

## 环境

- JDK 17（本地验证版本 17.0.7）
- Maven 3.9+（本地验证版本 3.9.9）
- 在线调用时才需要模型 API Key；测试不需要

## 克隆与运行

```bash
git clone https://github.com/kennethfan/java-agent-demos.git
cd java-agent-demos
```

## 模型接入

默认接 DeepSeek（OpenAI 兼容的 Chat Completions 协议），全部通过环境变量配置，不落盘：

| 变量 | 默认值 | 说明 |
|---|---|---|
| `LLM_API_KEY` | 无（必填） | 模型 API Key |
| `LLM_BASE_URL` | `https://api.deepseek.com` | 兼容 `/chat/completions` 的地址 |
| `LLM_MODEL` | `deepseek-chat` | 模型名 |

切换其它厂商时只改 `LLM_BASE_URL` 和 `LLM_MODEL`，例如通义百炼的 OpenAI 兼容地址、OpenAI 官方地址、本地 Ollama 的 `/v1`。

## 快速开始（A1）

在仓库根目录执行：

```bash
# 离线跑全部单测（脚本化模型 + WireMock，不访问外网）
mvn -q -o test

# 真实调用（需要 key）
export LLM_API_KEY=sk-xxx
mvn -q -DskipTests -pl a01-minimal-agent -am package exec:java
```

也可以自定义问题：

```bash
mvn -q -DskipTests -pl a01-minimal-agent -am package exec:java \
  -Dexec.args="现在是几点？另外帮我算一下 123 + 456。"
```

> 说明：`-pl a01-minimal-agent -am` 会连同 `agent-core` 一起构建；父 POM 默认跳过 `exec:java`，因此只有 `a01-minimal-agent` 会真正启动 `Main`。

## 模块

| 模块 | 对应篇目 | 状态 |
|---|---|---|
| `agent-core` | 公共核心：消息模型、OpenAI 兼容客户端、工具注册表、Agent 循环、注解工具、并行执行、MCP 适配、上下文与记忆、RAG 检索与引用、规划与反思、工作流与断点、多 Agent 编排、可观测性与评测、安全护栏、流式/重试/熔断/限流/缓存/路由/成本 | ✅ 已实现（A1–A12 用到的部分） |
| `a01-minimal-agent` | A1 一个 Agent 的本质：模型 + 工具 + 循环 | ✅ |
| `a02-tool-system` | A2 Function Calling 与工具系统：注解 Schema、校验、副作用分级、并行、MCP 初探 | ✅ |
| `a03-context-memory` | A3 上下文工程与记忆：token 预算、滚动摘要、长期记忆检索、安全注入 | ✅ |
| `a04-rag` | A4 RAG 实战：切分、Embedding、召回、重排、带引用回答 | ✅ |
| `a05-plan-reflect` | A5 规划与反思：预算、死循环检测、Plan-and-Execute、评审与修订 | ✅ |
| `a06-workflow` | A6 工作流 vs 自主 Agent：显式图、确定性优先、人工审批暂停/恢复、文件断点 | ✅ |
| `a07-multi-agent` | A7 多 Agent 系统：Supervisor、角色 Worker、消息协议、交接白名单、轨迹与成本 | ✅ |
| `a08-evals-observability` | A8 评测与可观测性：规则/裁判评测、JUnit 5 动态用例、Span 指标与成本估算 | ✅ |
| `a09-security` | A9 安全与护栏：最小权限、人工审批、脱敏、注入内容包装、白名单命令执行 | ✅ |
| `a10-reliability` | A10 成本性能与稳定性：SSE 流式、超时/重试/熔断/降级、限流并发、缓存、模型路由、token 成本核算 | ✅ |
| `a11-frameworks` | A11 框架选型与迁移：版本矩阵内核（离线）+ 六个独立框架实验室（首次联网） | ✅ |
| `a12-coding-agent` | A12 综合实战：工作区沙箱、文件/搜索/补丁回滚、命令与 Git 工具、审批审计、RepoMap、Coding Agent、A8 评测 | ✅ |
| `a13-frontier` | A13 前沿与评估基准：MCP/A2A/AG-UI 协议形状、多模态 content parts、Computer Use 护栏、基准卡片与 pass@k（离线演示，非完整协议实现） | ✅ |
| `x01-mcp-server` | X1 MCP 服务端开发：MCP Java SDK 2.2.1、stdio 与 Streamable HTTP（嵌入式 Tomcat）、真实 SDK 客户端离线/本地回环测试 | ✅ |
| `x02-jdk21-concurrency` | X2 JDK 21 虚拟线程与结构化并发：虚拟线程工具批次（只读并行/写串行/限流/超时保序）+ `StructuredTaskScope` 全有或全无/竞速；仅 JDK 21 profile 激活 | ✅ |

## A2 快速开始

```bash
export LLM_API_KEY=sk-xxx
mvn -q -DskipTests -pl a02-tool-system -am package exec:java
```

## A3 快速开始

```bash
export LLM_API_KEY=sk-xxx
mvn -q -DskipTests -pl a03-context-memory -am package exec:java
```

## A4 快速开始

```bash
export LLM_API_KEY=sk-xxx
mvn -q -DskipTests -pl a04-rag -am package exec:java
```

## A5 快速开始

```bash
export LLM_API_KEY=sk-xxx
mvn -q -DskipTests -pl a05-plan-reflect -am package exec:java
```

## A6 快速开始

```bash
# 不需要 Key：可运行确定性路径
mvn -q -DskipTests -pl a06-workflow -am package exec:java

# 配置 Key 后额外运行 AI 摘要 + 人工审批暂停/恢复
export LLM_API_KEY=sk-xxx
mvn -q -DskipTests -pl a06-workflow -am package exec:java
```

## A7 快速开始

```bash
export LLM_API_KEY=sk-xxx
mvn -q -DskipTests -pl a07-multi-agent -am package exec:java
```

## A8 快速开始

```bash
export LLM_API_KEY=sk-xxx
# 可选：成本估算单价与通过率阈值
export LLM_INPUT_USD_PER_MILLION=0.27
export LLM_OUTPUT_USD_PER_MILLION=1.10
export EVAL_MIN_PASS_RATE=0.67

mvn -q -DskipTests -pl a08-evals-observability -am package exec:java
```

## A9 快速开始（无需 Key）

```bash
mvn -q -DskipTests -pl a09-security -am package exec:java
```

## A10 快速开始（无需 Key，离线演示）

```bash
mvn -q -DskipTests -pl a10-reliability -am package exec:java
```

## A11 快速开始（框架选型）

```bash
# 离线版本矩阵内核（无需 Key）
mvn -q -DskipTests -pl a11-frameworks -am package exec:java

# 框架实验室（首次构建需联网；Embabel 需 JDK 21，详见 demos/a11-frameworks/README.md）
cd a11-frameworks/labs/spring-ai-lab && mvn -q test
```

## A12 快速开始

```bash
cd demos

# 离线测试（无需 Key；A12 13 个测试）
mvn -q -o test

# 真实模型运行（需 Key；默认拒绝审批，仅演示可显式自动批准）
export LLM_API_KEY=sk-xxx
export CODING_AGENT_AUTO_APPROVE=true
mvn -q -DskipTests -pl a12-coding-agent -am package exec:java
```

## A13 快速开始

```bash
cd demos

# 离线测试（无需 Key、不访问网络；A13 新增 11 个测试）
mvn -q -o test

# 离线演示：MCP/A2A/AG-UI 形状、多模态、Computer Use 护栏、基准与 pass@k
mvn -q -o -DskipTests -pl a13-frontier -am package exec:java
```

## X1 快速开始

首次构建 X1 需联网下载 MCP Java SDK 2.2.1 与嵌入式 Tomcat 11（本机已缓存后可 `-o`）：

```bash
cd demos

# 离线测试（无需 Key；X1 6 个测试，含真实 MCP SDK 客户端走 stdio 子进程与本地 Streamable HTTP）
mvn -q -o test

# Streamable HTTP 模式（默认 127.0.0.1:8080/mcp）
mvn -q -o -DskipTests -pl x01-mcp-server -am package exec:java

# stdio 模式（给 MCP 客户端配置 command；见 x01-mcp-server/README.md）
x01-mcp-server/run-stdio.sh
```

> X1 模块不依赖 `agent-core`：MCP SDK 2.2.1 使用 Jackson 3，会与 agent-core 携带的旧 `jackson-annotations` 冲突（详见 `x01-mcp-server/README.md`）。

## X2 快速开始（JDK 21）

X2 使用 JDK 21 虚拟线程与 preview 的 `StructuredTaskScope`，通过 jenv 解析 JDK 21（默认主线 17 不构建 X2；父 POM 的 `jdk21-preview` profile 仅在 JDK `[21,22)` 激活）：

```bash
cd demos

# 用 jenv 管理的 JDK 21 作为 Maven JVM（不手写 JDK 安装路径）
export JAVA_HOME="$(JENV_VERSION=21.0.12.1 jenv javahome)"
java -version
mvn -q -o -pl x02-jdk21-concurrency -am test
mvn -q -o -DskipTests -pl x02-jdk21-concurrency -am package exec:exec

# 或在 JDK 21 下跑根聚合（包含 X2；实测 175 个测试）
mvn -q -o test
```

> X2 必须 JDK 21 + `--enable-preview`；`exec:java` 不适用于 preview，本模块用 `exec:exec` fork。JDK 17 下根 `mvn -q -o test` 仍为 166 个测试且不激活 X2（详见 `x02-jdk21-concurrency/README.md`）。

## 约定

- 不提交任何真实 Key，示例只读环境变量
- 单测默认离线可跑；真实网络冒烟单独执行
- 每篇的代码改动尽量小步、可运行，文章与代码路径一一对应

## License

[MIT](./LICENSE)
