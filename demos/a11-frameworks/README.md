# A11 · 框架选型与迁移

本模块对应系列第 11 篇（扩展篇）：**不把框架当银弹，也不重复造轮子**。包含两部分：

1. `a11-frameworks` 本体（离线、无框架依赖）：核实并锁定 6 个候选框架的稳定版本，提供 JDK 17/21 兼容矩阵与 `Main` 演示；
2. `labs/` 六个**独立 Maven 实验室**：每个框架一个最小工程，避免同一 classpath 的 Jackson/Spring/OpenAI SDK 版本互相冲突；首次构建需联网从 Maven Central 下载依赖。

> 版本快照：2026-12-22 通过 Maven Central `maven-metadata.xml` 与 POM 核实；升级前请重新核对并跑 A8 评测回归。

## 版本矩阵（写作时最新稳定版）

| 框架 | 坐标 | Java 要求 | 定位 |
|---|---|---|---|
| Spring AI | `org.springframework.ai:spring-ai-openai:2.1.1` | 17+（字节码 61） | Spring 生态统一抽象 |
| LangChain4j | `dev.langchain4j:langchain4j-open-ai:1.25.0` | 17+（字节码 61） | 独立模块化 Agent 框架 |
| openai-java | `com.openai:openai-java:5.10.0` | 8+（字节码 52；本系列按 17 使用） | 官方低层模型 SDK |
| Google ADK for Java | `com.google.adk:google-adk:2.0.1` | 17+（字节码 61） | code-first Agent/多 Agent 平台 |
| Embabel | `com.embabel.agent:embabel-agent-api:1.5.5` | **21+（字节码 65）** | Kotlin/Spring 注解式 Agent |
| LangGraph4j | `org.bsc.langgraph4j:langgraph4j-core:1.9.15` | 17+（字节码 61） | 状态图/检查点编排 |

说明：

- LangGraph4j 的 Maven `latest` 是 `2.0.0-beta3`，属预发布，不纳入稳定基线；本模块锁定最后稳定版 `1.9.15`。
- Embabel `1.5.5` 需要 Java 21，**无法在系列 JDK 17 基线编译/运行**；其实验室单独用 JDK 21 验证，标注为“升级 JDK 后再评估”。

## 运行（离线内核，无需 Key）

在仓库根目录执行：

```bash
mvn -q -DskipTests -pl a11-frameworks -am package exec:java
```

输出六框架版本、适配点/注意点，以及 JDK 17/21 过滤结果。

## 运行六个框架实验室

> 首次构建需联网解析依赖并写入本机 `~/.m2`；之后可 `-o` 离线运行。实验室是独立 Maven 工程，不在根聚合工程的默认模块中，因此不会阻塞 A1–A10 的离线构建。

```bash
cd demos/a11-frameworks/labs/spring-ai-lab    && mvn -q test
cd ../langchain4j-lab                         && mvn -q test
cd ../openai-java-lab                         && mvn -q test
cd ../adk-java-lab                            && mvn -q test
cd ../langgraph4j-lab                         && mvn -q test

# Embabel 1.5.5 需要 Java 21；本机示例使用 Corretto 21：
cd ../embabel-lab
JAVA_HOME=/Users/kenneth/Library/Java/JavaVirtualMachines/corretto-21.0.12.1/Contents/Home mvn -q test
```

各实验室验证内容（全部离线、不访问真实模型服务）：

| 实验室 | 代码 | 测试方式 | 结果 |
|---|---|---|---|
| `spring-ai-lab` | `SpringAiBridge`：中性输入 → Spring AI `Prompt`/`Message` → 读取 `AssistantMessage` 文本 | 假 `org.springframework.ai.chat.model.ChatModel` 捕获 `Prompt` | 1/1 通过 |
| `langchain4j-lab` | `LangChain4jBridge`：映射为 `SystemMessage`/`UserMessage`，调用 `OpenAiChatModel` | 本地回环 `HttpServer` 模拟 OpenAI 响应 | 1/1 通过 |
| `openai-java-lab` | `OpenAiJavaBridge`：`OpenAIOkHttpClient` + `ChatCompletionCreateParams` + usage | 本地回环 `HttpServer` 模拟 OpenAI 响应 | 1/1 通过 |
| `adk-java-lab` | `AdkAgentFactory`：`LlmAgent.builder()` 声明 Agent/Instruction/Model | 离线构建并断言字段 | 1/1 通过 |
| `langgraph4j-lab` | `RefundGraphSample`：状态图节点/边/`compile()`/`invoke()` | 无模型依赖，直接跑图 | 1/1 通过 |
| `embabel-lab` | `SupportEmbabelAgent`：`@Agent`/`@Action`/`@AchievesGoal` | JDK 21 编译 + 反射断言注解 | 1/1 通过 |

## 离线测试

在仓库根目录执行：

```bash
mvn -q -o test
```

默认聚合测试包含 `a11-frameworks` 的 3 个测试，总计 **136** 个；`labs/` 下 6 个测试单独构建（5 个 JDK 17、1 个 JDK 21），全部通过后全量共 142 个。

- `FrameworkCatalogTest`：锁定六个稳定版本（排除 beta/RC/SNAPSHOT）、JDK 17 过滤掉 Embabel、JDK 21 全量、坐标与分类一致性

## 注意事项

- 实验室里的“桥接/版本”只用于演示 API 形态与迁移边界，不构成性能、质量或安全性排名；
- 版本与 API 变化很快：Spring AI 2.x、LangChain4j 1.x、openai-java 5.x 的 Jackson/Spring 依赖与新版本悬殊，混用前用 `mvn dependency:tree` 检查冲突；
- 版本升级、模型切换与框架迁移都必须配合 A8 评测集回归（通过率、成本、延迟、安全性），不要只看“代码能编译”；
- 桥接代码说明迁移应止于适配层：业务层依赖自己的 Port；框架类型只出现在 adapter/configuration 中；
- 无真实模型 Key 的本仓库不包含对真实服务的冒烟测试；需要时自备环境变量并用 A10 的超时/重试/成本护栏。
