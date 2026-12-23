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

```text
messages + tools  →  message
```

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

```text
java-agent-series/demos/
├── pom.xml                         # 聚合 POM，统一版本与插件
├── agent-core/                     # 共享核心
│   └── src/main/java/com/example/agent/core/
│       ├── model/Message.java      # 消息模型
│       ├── model/ToolCall.java     # 工具调用
│       ├── model/ToolDefinition.java
│       ├── model/ChatResponse.java
│       ├── llm/ChatModel.java      # 模型能力接口
│       ├── llm/OpenAiCompatibleClient.java
│       ├── tool/Tool.java          # 工具接口
│       ├── tool/ToolRegistry.java  # 注册 / 执行 / 兜底
│       ├── agent/Agent.java        # 循环
│       └── agent/AgentResult.java
└── a01-minimal-agent/              # 本篇示例
    ├── src/main/java/com/example/agent/a01/
    │   ├── Main.java
    │   ├── AddTool.java
    │   └── TimeTool.java
    └── src/test/java/com/example/agent/a01/MinimalAgentTest.java
```

依赖很少：Jackson 解析/序列化 JSON，JDK 17 自带的 `HttpClient` 发请求，测试用 JUnit 5 + WireMock。没有 Spring，也没有 Agent 框架。

### 3.1 三个 POM

聚合 POM 统一管理模块、版本和插件：

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
  <modelVersion>4.0.0</modelVersion>

  <groupId>com.example.agent</groupId>
  <artifactId>agent-demos</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <packaging>pom</packaging>
  <name>Java Agent 开发实战 · 示例工程</name>

  <modules>
    <module>agent-core</module>
    <module>a01-minimal-agent</module>
  </modules>

  <properties>
    <maven.compiler.release>17</maven.compiler.release>
    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
    <jackson.version>2.19.2</jackson.version>
    <junit.version>5.9.3</junit.version>
    <wiremock.version>2.33.2</wiremock.version>
  </properties>

  <dependencyManagement>
    <dependencies>
      <dependency>
        <groupId>com.fasterxml.jackson.core</groupId>
        <artifactId>jackson-databind</artifactId>
        <version>${jackson.version}</version>
      </dependency>
      <dependency>
        <groupId>org.junit.jupiter</groupId>
        <artifactId>junit-jupiter</artifactId>
        <version>${junit.version}</version>
        <scope>test</scope>
      </dependency>
      <dependency>
        <groupId>com.github.tomakehurst</groupId>
        <artifactId>wiremock-jre8-standalone</artifactId>
        <version>${wiremock.version}</version>
        <scope>test</scope>
      </dependency>
      <dependency>
        <groupId>com.example.agent</groupId>
        <artifactId>agent-core</artifactId>
        <version>${project.version}</version>
      </dependency>
    </dependencies>
  </dependencyManagement>

  <build>
    <plugins>
      <!-- 默认跳过 exec:java；只有篇目模块（如 a01）显式把 skip 设为 false 才会执行入口类 -->
      <plugin>
        <groupId>org.codehaus.mojo</groupId>
        <artifactId>exec-maven-plugin</artifactId>
        <configuration>
          <skip>true</skip>
          <mainClass>com.example.agent.Noop</mainClass>
        </configuration>
      </plugin>
    </plugins>
    <pluginManagement>
      <plugins>
        <plugin>
          <groupId>org.apache.maven.plugins</groupId>
          <artifactId>maven-compiler-plugin</artifactId>
          <version>3.14.1</version>
          <configuration>
            <release>${maven.compiler.release}</release>
          </configuration>
        </plugin>
        <plugin>
          <groupId>org.apache.maven.plugins</groupId>
          <artifactId>maven-resources-plugin</artifactId>
          <version>3.3.1</version>
        </plugin>
        <plugin>
          <groupId>org.apache.maven.plugins</groupId>
          <artifactId>maven-surefire-plugin</artifactId>
          <version>3.5.6</version>
        </plugin>
        <plugin>
          <groupId>org.apache.maven.plugins</groupId>
          <artifactId>maven-jar-plugin</artifactId>
          <version>3.4.1</version>
        </plugin>
        <plugin>
          <groupId>org.apache.maven.plugins</groupId>
          <artifactId>maven-install-plugin</artifactId>
          <version>3.1.4</version>
        </plugin>
        <plugin>
          <groupId>org.apache.maven.plugins</groupId>
          <artifactId>maven-clean-plugin</artifactId>
          <version>3.2.0</version>
        </plugin>
        <plugin>
          <groupId>org.codehaus.mojo</groupId>
          <artifactId>exec-maven-plugin</artifactId>
          <version>3.6.3</version>
        </plugin>
      </plugins>
    </pluginManagement>
  </build>
</project>
```

`agent-core` 只依赖 Jackson，测试加 JUnit 和 WireMock（这个模块的所有工具、消息模型都被后续篇目复用）：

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

  <artifactId>agent-core</artifactId>
  <name>agent-core</name>

  <dependencies>
    <dependency>
      <groupId>com.fasterxml.jackson.core</groupId>
      <artifactId>jackson-databind</artifactId>
    </dependency>
    <dependency>
      <groupId>org.junit.jupiter</groupId>
      <artifactId>junit-jupiter</artifactId>
      <scope>test</scope>
    </dependency>
    <dependency>
      <groupId>com.github.tomakehurst</groupId>
      <artifactId>wiremock-jre8-standalone</artifactId>
      <scope>test</scope>
    </dependency>
  </dependencies>
</project>
```

`a01-minimal-agent` 依赖 `agent-core`，并配置 `exec:java` 的入口类：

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

  <artifactId>a01-minimal-agent</artifactId>
  <name>a01-minimal-agent</name>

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
          <mainClass>com.example.agent.a01.Main</mainClass>
        </configuration>
      </plugin>
    </plugins>
  </build>
</project>
```

注意父 POM 默认把 `exec:java` 的 `skip` 设为 `true`，只有篇目模块覆盖为 `false`。这样在 `demos/` 下执行一条命令时，只有 `a01-minimal-agent` 的 `Main` 会被启动。

### 3.2 消息模型：先把协议字段对齐

协议里我们有四种角色的消息。用 Java record 表达，字段名和 JSON 对齐：

```java
package com.example.agent.core.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * 对话消息，字段与 OpenAI Chat Completions 协议对齐。
 *
 * @param role        system / user / assistant / tool
 * @param content     消息文本
 * @param toolCallId  role=tool 时，对应 assistant 返回的 tool_call id
 * @param toolCalls   role=assistant 时，模型请求调用的工具列表
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record Message(
        String role,
        String content,
        @JsonProperty("tool_call_id") String toolCallId,
        @JsonProperty("tool_calls") List<ToolCall> toolCalls
) {

    public Message {
        // 模型请求调用工具时 content 常为 null，回传请求时统一给空串，兼容更多厂商实现。
        if ("assistant".equals(role) && content == null && toolCalls != null && !toolCalls.isEmpty()) {
            content = "";
        }
    }

    public static Message system(String content) {
        return new Message("system", content, null, null);
    }

    public static Message user(String content) {
        return new Message("user", content, null, null);
    }

    public static Message assistant(String content, List<ToolCall> toolCalls) {
        return new Message("assistant", content, null,
                (toolCalls == null || toolCalls.isEmpty()) ? null : List.copyOf(toolCalls));
    }

    public static Message tool(String toolCallId, String content) {
        return new Message("tool", content, toolCallId, null);
    }
}
```

两个细节值得注意：

- `tool_call_id` 只在 `role=tool` 的消息里出现，必须和模型返回的 `id` 完全一致；
- 当模型请求调用工具时，`content` 往往是 `null`。回填给下一轮请求前，我在紧凑构造器里把这种 assistant 消息的 `content` 规范成空字符串，兼容更多厂商实现。

工具调用和响应体的模型：

```java
package com.example.agent.core.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 模型返回的一次工具调用。
 *
 * @param id       调用唯一标识，回填 tool 消息时必须原样带回
 * @param type     固定为 "function"
 * @param function 函数名与参数（arguments 是 JSON 字符串）
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ToolCall(String id, String type, Function function) {

    public ToolCall {
        if (type == null || type.isBlank()) {
            type = "function";
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Function(String name, String arguments) {
    }
}
```

```java
package com.example.agent.core.model;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 发给模型的工具声明（OpenAI tools 数组中的一项）。
 */
public record ToolDefinition(String type, Function function) {

    public static ToolDefinition of(String name, String description, JsonNode parameters) {
        return new ToolDefinition("function", new Function(name, description, parameters));
    }

    public record Function(String name, String description, JsonNode parameters) {
    }
}
```

```java
package com.example.agent.core.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * Chat Completions 响应中我们关心的字段。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ChatResponse(String id, List<Choice> choices, Usage usage) {

    public Message firstMessage() {
        if (choices == null || choices.isEmpty()) {
            throw new IllegalStateException("模型响应中没有 choices");
        }
        return choices.get(0).message();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Choice(
            Integer index,
            Message message,
            @JsonProperty("finish_reason") String finishReason
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Usage(
            @JsonProperty("prompt_tokens") Integer promptTokens,
            @JsonProperty("completion_tokens") Integer completionTokens,
            @JsonProperty("total_tokens") Integer totalTokens
    ) {
    }
}
```

### 3.3 模型调用：JDK HttpClient 就够了

抽象出 `ChatModel` 接口，让循环不关心背后是哪家厂商：

```java
package com.example.agent.core.llm;

import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolDefinition;

import java.util.List;

/**
 * 一次对话补全。实现可以是真实 HTTP 客户端，也可以是测试里的脚本化替身。
 */
public interface ChatModel {

    ChatResponse chat(List<Message> messages, List<ToolDefinition> tools);
}
```

实现类只做四件事：拼 JSON、POST `/chat/completions`、检查 HTTP 状态、反序列化。超时设为连接 10 秒、请求 120 秒；非 2xx 时把状态码和截断后的响应体抛成 `LlmException`：

```java
package com.example.agent.core.llm;

import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolDefinition;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * OpenAI 兼容的 Chat Completions 客户端（JDK HttpClient + Jackson，零框架依赖）。
 *
 * <p>默认对接 DeepSeek：baseUrl=https://api.deepseek.com，model=deepseek-chat。</p>
 */
public class OpenAiCompatibleClient implements ChatModel {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(120);
    private static final int MAX_ERROR_BODY = 500;

    private final HttpClient http;
    private final ObjectMapper mapper;
    private final String endpoint;
    private final String apiKey;
    private final String model;

    public OpenAiCompatibleClient(String baseUrl, String apiKey, String model) {
        this(HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build(),
                new ObjectMapper(), baseUrl, apiKey, model);
    }

    /** 包级构造器，便于测试时注入 HttpClient / ObjectMapper。 */
    OpenAiCompatibleClient(HttpClient http, ObjectMapper mapper,
                           String baseUrl, String apiKey, String model) {
        this.http = Objects.requireNonNull(http, "http");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.endpoint = endpoint(Objects.requireNonNull(baseUrl, "baseUrl"));
        this.apiKey = Objects.requireNonNull(apiKey, "apiKey");
        this.model = Objects.requireNonNull(model, "model");
    }

    private static String endpoint(String baseUrl) {
        String base = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return base.endsWith("/chat/completions") ? base : base + "/chat/completions";
    }

    @Override
    public ChatResponse chat(List<Message> messages, List<ToolDefinition> tools) {
        String body = buildRequestBody(messages, tools);

        HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(REQUEST_TIMEOUT)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new LlmException("调用模型失败: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LlmException("调用模型被中断", e);
        }

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new LlmException("模型返回 HTTP " + response.statusCode() + ": "
                    + abbreviate(response.body(), MAX_ERROR_BODY));
        }

        try {
            return mapper.readValue(response.body(), ChatResponse.class);
        } catch (JsonProcessingException e) {
            throw new LlmException("解析模型响应失败: " + e.getOriginalMessage(), e);
        }
    }

    private String buildRequestBody(List<Message> messages, List<ToolDefinition> tools) {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", model);
        root.set("messages", mapper.valueToTree(messages));
        if (tools != null && !tools.isEmpty()) {
            root.set("tools", mapper.valueToTree(tools));
        }
        try {
            return mapper.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new LlmException("构造请求体失败", e);
        }
    }

    private static String abbreviate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max) + "...";
    }
}
```

Key 从哪里来？`Main` 只读环境变量 `LLM_API_KEY`，`LLM_BASE_URL` 和 `LLM_MODEL` 有默认值。**代码里没有任何硬编码 Key**，`.env` 也不提交。

### 3.4 工具：把“能做的一件事”封装起来

工具接口很直白：名字、说明、参数 Schema、执行方法。

```java
package com.example.agent.core.tool;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 模型可以调用的一个工具。
 */
public interface Tool {

    /** 工具名，需在注册表内唯一，模型据此选择工具。 */
    String name();

    /** 给模型看的用途说明，越清晰模型选得越准。 */
    String description();

    /** 参数的 JSON Schema（type=object 的对象）。 */
    JsonNode parameters();

    /**
     * 执行工具并返回文本结果。
     * 抛出的异常会被 {@link ToolRegistry} 捕获并转成模型可见的 ERROR 文本。
     */
    String execute(JsonNode arguments) throws Exception;
}
```

`ToolRegistry` 负责三件容易出错的事：

1. 把注册的 Java 工具转成发给模型的 `tools` 数组；
2. 解析模型传来的 `arguments`（它是**字符串里包着 JSON**，要二次解析）；
3. **任何工具异常都转成 `ERROR: ...` 文本**，让模型看到失败并决定下一步，而不是让整个循环崩掉。同时限制结果长度，避免把超长的工具输出塞回上下文。

```java
package com.example.agent.core.tool;

import com.example.agent.core.model.ToolCall;
import com.example.agent.core.model.ToolDefinition;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 工具注册表：负责登记工具、导出工具声明、执行模型请求的调用。
 */
public class ToolRegistry {

    private static final int MAX_RESULT_CHARS = 8000;

    private final Map<String, Tool> tools = new LinkedHashMap<>();
    private final ObjectMapper mapper;

    public ToolRegistry(ObjectMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    public ToolRegistry register(Tool tool) {
        Objects.requireNonNull(tool, "tool");
        if (tools.putIfAbsent(tool.name(), tool) != null) {
            throw new IllegalArgumentException("工具重复注册: " + tool.name());
        }
        return this;
    }

    /** 转成发给模型的 tools 字段。 */
    public List<ToolDefinition> definitions() {
        List<ToolDefinition> list = new ArrayList<>(tools.size());
        for (Tool tool : tools.values()) {
            list.add(ToolDefinition.of(tool.name(), tool.description(), tool.parameters()));
        }
        return List.copyOf(list);
    }

    /**
     * 执行一次工具调用。任何错误都转成文本返回给模型，而不是让整个 Agent 崩掉。
     */
    public String execute(ToolCall call) {
        if (call == null || call.function() == null) {
            return "ERROR: 非法的工具调用";
        }
        String name = call.function().name();
        Tool tool = tools.get(name);
        if (tool == null) {
            return "ERROR: 未知工具 " + name;
        }
        JsonNode args;
        try {
            String raw = call.function().arguments();
            args = (raw == null || raw.isBlank()) ? mapper.createObjectNode() : mapper.readTree(raw);
        } catch (Exception e) {
            return "ERROR: 工具参数不是合法 JSON: " + e.getMessage();
        }
        try {
            String result = tool.execute(args);
            return abbreviate(result == null ? "" : result);
        } catch (Exception e) {
            return "ERROR: 工具执行失败: " + e.getMessage();
        }
    }

    private static String abbreviate(String result) {
        if (result.length() <= MAX_RESULT_CHARS) {
            return result;
        }
        return result.substring(0, MAX_RESULT_CHARS)
                + "\n...（结果过长，已截断，共 " + result.length() + " 字符）";
    }
}
```

### 3.5 Agent 核心：二十几行的循环

循环的骨架如下，真正“Agent”的部分全在这里：

```java
package com.example.agent.core.agent;

import com.example.agent.core.model.Message;

import java.util.List;

/**
 * 一次 Agent 运行的完整结果。
 *
 * @param answer         最终回答；达到步数上限时为 null
 * @param transcript     完整消息轨迹（system / user / assistant / tool ...）
 * @param steps          实际调用模型的轮数
 * @param stoppedByLimit 是否因为达到 maxSteps 而停止
 */
public record AgentResult(String answer, List<Message> transcript, int steps, boolean stoppedByLimit) {
}
```

```java
package com.example.agent.core.agent;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import com.example.agent.core.tool.ToolRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 最小 Agent：模型决策 -> 执行工具 -> 把结果喂回模型，直到模型不再请求工具。
 */
public final class Agent {

    public static final int DEFAULT_MAX_STEPS = 10;

    private final ChatModel model;
    private final ToolRegistry tools;
    private final String systemPrompt;
    private final int maxSteps;

    public Agent(ChatModel model, ToolRegistry tools, String systemPrompt) {
        this(model, tools, systemPrompt, DEFAULT_MAX_STEPS);
    }

    public Agent(ChatModel model, ToolRegistry tools, String systemPrompt, int maxSteps) {
        this.model = Objects.requireNonNull(model, "model");
        this.tools = Objects.requireNonNull(tools, "tools");
        this.systemPrompt = systemPrompt == null ? "" : systemPrompt;
        if (maxSteps < 1) {
            throw new IllegalArgumentException("maxSteps 必须 >= 1");
        }
        this.maxSteps = maxSteps;
    }

    public AgentResult run(String userInput) {
        Objects.requireNonNull(userInput, "userInput");

        List<Message> transcript = new ArrayList<>();
        transcript.add(Message.system(systemPrompt));
        transcript.add(Message.user(userInput));

        for (int step = 1; step <= maxSteps; step++) {
            // 每一轮都把「至今为止的全部消息 + 工具声明」交给模型决策
            ChatResponse response = model.chat(List.copyOf(transcript), tools.definitions());
            Message assistant = response.firstMessage();
            transcript.add(assistant);

            List<ToolCall> calls = assistant.toolCalls();
            if (calls == null || calls.isEmpty()) {
                // 不再请求工具，说明模型给出了最终回答
                return new AgentResult(assistant.content(), List.copyOf(transcript), step, false);
            }
            // 逐个执行工具，并把结果按 tool_call_id 回填
            for (ToolCall call : calls) {
                transcript.add(Message.tool(call.id(), tools.execute(call)));
            }
        }
        return new AgentResult(null, List.copyOf(transcript), maxSteps, true);
    }
}
```

这段代码值得逐行对照：

- 初始 messages = system + user；
- 每轮把「全部历史消息 + 工具声明」发给模型；
- 模型返回 assistant 消息后**先原样追加到 messages**（包含 `tool_calls`），再执行工具；
- 每个工具结果作为一条 `role=tool` 的消息追加，携带对应的 `tool_call_id`；
- 如果响应里没有 `tool_calls`，当前 assistant 的 `content` 就是最终答案；
- 循环达到 `maxSteps` 仍未结束，返回 `stoppedByLimit=true`，而不是无限转下去。

### 3.6 两个工具和入口

```java
package com.example.agent.a01;

import com.example.agent.core.tool.Tool;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * 计算器工具：返回 a + b 的结果。
 */
public class AddTool implements Tool {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public String name() {
        return "add";
    }

    @Override
    public String description() {
        return "计算两个数字之和，返回计算结果的文本";
    }

    @Override
    public JsonNode parameters() {
        ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        ObjectNode properties = schema.putObject("properties");
        properties.putObject("a").put("type", "number").put("description", "第一个加数");
        properties.putObject("b").put("type", "number").put("description", "第二个加数");
        schema.putArray("required").add("a").add("b");
        return schema;
    }

    @Override
    public String execute(JsonNode arguments) {
        if (!arguments.hasNonNull("a") || !arguments.hasNonNull("b")) {
            throw new IllegalArgumentException("缺少参数 a 或 b");
        }
        double result = arguments.get("a").asDouble() + arguments.get("b").asDouble();
        if (Double.isFinite(result) && result == Math.rint(result) && Math.abs(result) < 1e15) {
            return String.valueOf((long) result);
        }
        return String.valueOf(result);
    }
}
```

```java
package com.example.agent.a01;

import com.example.agent.core.tool.Tool;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 当前时间工具：演示模型需要外部实时信息时调用工具。
 */
public class TimeTool implements Tool {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss XXX");

    @Override
    public String name() {
        return "current_time";
    }

    @Override
    public String description() {
        return "获取当前日期和时间（Asia/Shanghai）";
    }

    @Override
    public JsonNode parameters() {
        ObjectNode schema = MAPPER.createObjectNode();
        schema.put("type", "object");
        schema.putObject("properties");
        return schema;
    }

    @Override
    public String execute(JsonNode arguments) {
        return ZonedDateTime.now(ZONE).format(FORMAT);
    }
}
```

入口把工具、客户端和系统提示组装起来：

```java
package com.example.agent.a01;

import com.example.agent.core.agent.Agent;
import com.example.agent.core.agent.AgentResult;
import com.example.agent.core.llm.OpenAiCompatibleClient;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * A1 最小可运行入口。
 *
 * <p>运行前设置环境变量：</p>
 * <pre>
 *   LLM_API_KEY=sk-xxx                       （必填）
 *   LLM_BASE_URL=https://api.deepseek.com    （可选，默认 DeepSeek）
 *   LLM_MODEL=deepseek-chat                  （可选）
 * </pre>
 */
public class Main {

    public static void main(String[] args) {
        String apiKey = System.getenv("LLM_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("缺少环境变量 LLM_API_KEY，示例不会发起真实调用。");
            System.err.println("用法（在 demos/ 目录下执行）：");
            System.err.println("  LLM_API_KEY=sk-xxx mvn -q -DskipTests -pl a01-minimal-agent -am package exec:java");
            System.exit(1);
        }
        String baseUrl = envOrDefault("LLM_BASE_URL", "https://api.deepseek.com");
        String model = envOrDefault("LLM_MODEL", "deepseek-chat");

        ToolRegistry tools = new ToolRegistry(new ObjectMapper())
                .register(new AddTool())
                .register(new TimeTool());

        Agent agent = new Agent(
                new OpenAiCompatibleClient(baseUrl, apiKey, model),
                tools,
                "你是一个简洁的助手。需要计算或实时信息时，先调用工具，再根据工具结果回答；"
                        + "拿到结果后不要重复调用同一个工具。",
                10);

        String question = args.length > 0
                ? String.join(" ", args)
                : "现在是几点？另外帮我算一下 17 + 25。";

        AgentResult result = agent.run(question);
        if (result.stoppedByLimit()) {
            System.err.println("已达到最大步数，Agent 停止。");
        }
        System.out.println("问题：" + question);
        System.out.println("回答：" + result.answer());
        System.out.println("步数：" + result.steps());
    }

    private static String envOrDefault(String key, String fallback) {
        String value = System.getenv(key);
        return (value == null || value.isBlank()) ? fallback : value;
    }
}
```

在 `demos/` 目录下执行即可看到效果：

```bash
# 离线跑测试（不需要 Key，也不访问外网）
mvn -q -o test

# 真实调用（需要 Key）
export LLM_API_KEY=sk-xxx
mvn -q -DskipTests -pl a01-minimal-agent -am package exec:java
```

默认接 DeepSeek；可选改动 `LLM_BASE_URL`、`LLM_MODEL` 即可切到其它 OpenAI 兼容服务。

---

## 四、核心机制走读：五条消息讲清一次工具调用

以“帮我算 17 + 25”为例，看协议层到底发生了什么。第一轮请求里，`tools` 字段长这样（简化示意）：

```json
{
  "model": "deepseek-chat",
  "messages": [
    {"role": "system", "content": "你是一个简洁的助手……"},
    {"role": "user", "content": "17 + 25 等于几？"}
  ],
  "tools": [
    {
      "type": "function",
      "function": {
        "name": "add",
        "description": "计算两个数字之和，返回计算结果的文本",
        "parameters": {
          "type": "object",
          "properties": {
            "a": {"type": "number", "description": "第一个加数"},
            "b": {"type": "number", "description": "第二个加数"}
          },
          "required": ["a", "b"]
        }
      }
    }
  ]
}
```

模型返回的 assistant 消息（注意 `content` 为空，`tool_calls` 里是字符串化的参数）：

```json
{
  "role": "assistant",
  "content": "",
  "tool_calls": [
    {
      "id": "call_abc123",
      "type": "function",
      "function": {"name": "add", "arguments": "{\"a\":17,\"b\":25}"}
    }
  ]
}
```

Java 侧执行 `add.execute({"a":17,"b":25})`，拿到字符串 `"42"`，追加一条 tool 消息：

```json
{
  "role": "tool",
  "tool_call_id": "call_abc123",
  "content": "42"
}
```

下一轮请求的 messages 就变成：

```text
system
user: 17 + 25 等于几？
assistant: tool_calls=[call_abc123 add({"a":17,"b":25})]
tool: 42 (tool_call_id=call_abc123)
```

模型看到 tool 结果后，再返回最终 assistant 消息：

```json
{"role": "assistant", "content": "17 + 25 = 42"}
```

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

```java
package com.example.agent.a01;

import com.example.agent.core.agent.Agent;
import com.example.agent.core.agent.AgentResult;
import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class MinimalAgentTest {

    @Test
    void toolLoopComputesThroughAddTool() {
        Deque<ChatResponse> script = new ArrayDeque<>();
        script.add(toolCallResponse("call_1", "add", "{\"a\":2,\"b\":3}"));
        script.add(answerResponse("2 + 3 = 5"));
        ChatModel model = (messages, tools) -> script.removeFirst();

        ToolRegistry tools = new ToolRegistry(new ObjectMapper())
                .register(new AddTool())
                .register(new TimeTool());

        Agent agent = new Agent(model, tools, "你是一个简洁的助手。", 5);
        AgentResult result = agent.run("2 + 3 等于几？");

        assertFalse(result.stoppedByLimit());
        assertEquals("2 + 3 = 5", result.answer());
        assertEquals(2, result.steps());

        Message toolMessage = result.transcript().get(3);
        assertEquals("tool", toolMessage.role());
        assertEquals("call_1", toolMessage.toolCallId());
        assertEquals("5", toolMessage.content());
    }

    private static ChatResponse toolCallResponse(String id, String name, String arguments) {
        Message message = Message.assistant("", List.of(
                new ToolCall(id, "function", new ToolCall.Function(name, arguments))));
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, message, "tool_calls")), null);
    }

    private static ChatResponse answerResponse(String content) {
        Message message = Message.assistant(content, null);
        return new ChatResponse("resp",
                List.of(new ChatResponse.Choice(0, message, "stop")), null);
    }
}
```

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

```bash
mvn -q -DskipTests -pl a01-minimal-agent -am package exec:java \
  -Dexec.args="现在是几点？另外帮我算一下 17 + 25。"
```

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
