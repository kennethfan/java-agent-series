# Agent 开发实战 番外 X1 · MCP 服务端开发（Java）

**A2 与 A13 里，MCP 是“别人提供工具、我的 Agent 去用”；这一篇把方向反过来：把自己会的东西做成 MCP 服务端，让任何支持 MCP 的 Agent 来接。**

> **系列说明**
>
> 「Java Agent 开发实战」番外 X1（共 2 篇番外，另一篇为 X2）。A13 用内存 `McpBridge` 演示过 MCP 的消息形状；本篇使用真正的 **MCP Java SDK 2.2.1**，把本地文档搜索/读取与工单创建暴露为工具，分别通过 **stdio** 与 **Streamable HTTP** 提供服务，并用真实 SDK 客户端做离线测试。
>
> **代码基线**：JDK 17（jenv 当前为 17.0.7）· Maven 3.9.9 · MCP Java SDK 2.2.1 · Tomcat 11.0.30 · Jakarta Servlet 6.1
>
> **模型协议**：本篇不需要模型 Key；模型/Agent 由 MCP 客户端扮演（测试里是 SDK 客户端），示例不访问外网（除首次 Maven 下载依赖）
>
> **示例工程**：`demos/x01-mcp-server`；GitHub 源码：[java-agent-demos / x01-mcp-server](https://github.com/kennethfan/java-agent-demos/tree/main/x01-mcp-server)
>
> **本篇目标**：用官方 SDK 跑通 stdio 与 Streamable HTTP 两种 MCP 服务端传输；写清工具 schema/annotations、参数二次校验、协议错误与工具错误分层；用真实客户端验证 stdout 洁净、握手、会话与 Origin 拦截；记录 Jackson 3 依赖冲突等 Java 实战坑。

![同一套工具，两种传输](X1-MCPServer-figs/fig1-two-transports.png)

---

## 一、开篇：从“用 MCP”到“提供 MCP”

A2 里，模型通过 Function Calling 调本地工具；A13 里，我们在内存中模拟了 MCP 的 `initialize` / `tools/list` / `tools/call`；但真要把本地能力交给别的 Agent，得回答更工程的问题：

- 客户端怎么拉起我的进程、怎么知道我有几个工具、工具参数长什么样？
- stdout 里混进一行 Maven 日志或 Spring 启动 banner，JSON-RPC 解析为什么直接失败？
- 本地工具返回“文档不存在”时，应该抛异常、返回 JSON-RPC error，还是返回 `isError=true` 的 `CallToolResult`？
- 通过 HTTP 暴露时，浏览器里的恶意页面能不能访问 `http://localhost:8080/mcp`？Host/Origin 怎么校验？
- 引入 SDK 后为什么突然 `NoClassDefFoundError: JsonSerializeAs`？

这一篇的答案不是继续手写 JSON-RPC，而是**使用 MCP Java SDK 2.2.1**：

- 服务端工具定义用 SDK 的 `Tool`、`ToolAnnotations`、`McpServerFeatures.SyncToolSpecification`；
- **stdio 传输**：`StdioServerTransportProvider`，客户端把服务当作子进程，通过 stdin/stdout 交换换行分隔的 JSON-RPC；
- **Streamable HTTP 传输**：`HttpServletStreamableServerTransportProvider`，由嵌入式 Tomcat 11 承载，端点为 `/mcp`；
- 业务是纯 Java 的 `LocalToolService`：`search_docs`、`get_doc` 两个只读工具，加一个内存 `create_ticket` 写工具；
- 测试不 mock：用真实的 MCP SDK 客户端通过 stdio 子进程和本地 Streamable HTTP 做 `initialize → tools/list → tools/call`；
- 安全边界：仅回环监听、Host/Origin 校验、参数与额外字段校验、工具错误与协议错误分层；同时明确示例没有认证/持久化，生产需补齐。

JDK 由 jenv 管理（本篇在默认 JDK 17 上运行）；测试启动 stdio 子进程使用当前 JVM 的 `java.home`，不硬编码某个 JDK 安装路径。

---

## 二、背景与问题定义

### 2.1 MCP 服务端的职责

对客户端来说，一个 MCP 服务端至少提供三类能力：tools（可执行工具）、resources（可读取资源）、prompts（提示模板）；本篇聚焦最常用的**工具服务端**：

1. `initialize`：协商协议版本，声明服务端能力（本例只有 `tools`）；
2. `notifications/initialized`：客户端确认初始化完成（通知无需响应）；
3. `tools/list`：返回工具名、描述、`inputSchema` 与 `annotations`（如 `readOnlyHint`、`idempotentHint`）；
4. `tools/call`：接收工具名与参数，执行 handler，返回 `content` 与 `isError`。

此外还有 SDK 处理的协议层细节：JSON-RPC 请求/响应/通知、错误码、取消、会话、SSE 流、HTTP 头部校验等。**这些都应该交给官方 SDK，而不是在业务代码里重造。** [MCP 规范](https://modelcontextprotocol.io/specification/latest) 与 [MCP Java SDK 文档](https://java.sdk.modelcontextprotocol.io/latest/server/) 是接入时的最终依据。

### 2.2 stdio 与 Streamable HTTP：两种运行模型

| 维度 | stdio | Streamable HTTP |
|---|---|---|
| 连接方式 | 客户端作为父进程启动服务端子进程，通过 stdin/stdout 管道通信 | 服务端监听 HTTP 端点（本例 `/mcp`），客户端 POST/GET/DELETE |
| 消息形态 | 每行一条 JSON-RPC；stdout 只写协议 | JSON-RPC over HTTP；响应可为 JSON 或 SSE 流；用会话 ID 维持上下文 |
| 生命周期 | 跟随客户端进程；stdin 关闭/客户端终止即结束 | 长期运行；多个客户端/会话并存，需处理会话清理与容器生命周期 |
| 日志 | **必须写 stderr**；stdout 被污染协议就坏 | 日志可写 stderr/日志系统，但不要把密钥写日志 |
| 权限边界 | 继承启动用户的文件/进程权限，不是沙箱 | 多了一个网络入口；要防跨站/本地扫描/DNS rebinding，并做认证与授权 |
| 适合 | 本地开发工具、IDE/桌面 MCP 客户端、单用户单机能力 | 团队共享工具、远程服务、多客户端、Web/网关接入 |
| 协议版本 | SDK 2.2.1 支持 `2024-11-05 / 2025-03-26 / 2025-06-18 / 2025-11-25` | Transport 支持 `2025-03-26 / 2025-06-18 / 2025-11-25`（实际以协商为准） |

同一个 `DemoMcpServer` 的工具规格与 handler，可以挂到两种传输上；变化的是进程模型、安全边界和运维方式。

### 2.3 需求、范围与取舍

| 需求 | 本篇实现 | 说明/边界 |
|---|---|---|
| 用官方 SDK 写服务端 | `io.modelcontextprotocol.sdk:mcp:2.2.1`，经典同步 `McpServer.sync` API | SDK 2.2.1 另有 `modern` 命名空间；本篇选用与官方 conformance servlet 相同的 `io.modelcontextprotocol.server.*` 同步 API |
| 两种传输 | stdio + Streamable HTTP（嵌入式 Tomcat 11） | 不支持旧版 HTTP+SSE 2024-11-05 客户端 |
| 本地工具 | `search_docs`、`get_doc`、`create_ticket` | 内存示例；写工具非幂等，不持久化、不对外网 |
| Schema 与错误语义 | `Tool` + JSON Schema + annotations；参数二次校验；工具错误 `isError=true` | annotations 是提示不是权限；协议错误由 SDK 处理 |
| 安全基线 | 只绑回环、Host/Origin 校验、拒绝额外字段、错误不泄露堆栈 | 无认证/无鉴权/无限流；生产必须补齐 |
| 可重复测试 | 真实 SDK HTTP 客户端 + stdio 子进程客户端，6 个离线测试 | 不依赖外部网络（首次下载依赖除外）；不调用模型 |
| 工程兼容 | 独立于 `agent-core`，避免 Jackson 3/2 注释包冲突 | 与已有 Jackson 2 项目集成时需处理依赖收敛 |

明确不做：OAuth、TLS 终止、多租户、数据库、工具执行审批、MCP resources/prompts/sampling、旧 SSE 传输、完整 MCP conformance 套件；这些放到练习或生产接入。

---

## 三、最小可运行工程

> **本篇源码（GitHub）**：[java-agent-demos / x01-mcp-server](https://github.com/kennethfan/java-agent-demos/tree/main/x01-mcp-server)

```text
demos/x01-mcp-server/
├── pom.xml
├── README.md
├── run-stdio.sh                  # stdio 启动包装（stdout 只留协议）
└── src/main/java/com/example/agent/x01/
    ├── LocalToolService.java     # 本地业务：文档搜索/读取 + 内存工单
    ├── LocalOnlyHttpValidator.java # Host/Origin 回环校验
    ├── DemoMcpServer.java        # SDK：3 个 ToolSpecification + 两种传输构建
    ├── EmbeddedMcpHttpServer.java # 嵌入式 Tomcat 11 承载 /mcp
    └── Main.java                 # --http（默认） / --stdio / --help
```

模块加入父 POM：`<module>x01-mcp-server</module>`。依赖如下（父 POM 已管理其他模块；X1 独立于 `agent-core`）：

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

  <artifactId>x01-mcp-server</artifactId>
  <name>x01-mcp-server</name>

  <properties>
    <mcp.sdk.version>2.2.1</mcp.sdk.version>
    <tomcat.version>11.0.30</tomcat.version>
  </properties>

  <dependencies>
    <!-- MCP Java SDK 2.2.1（bundle：mcp-core + Jackson 3 JSON 绑定）；本模块不依赖 agent-core -->
    <dependency>
      <groupId>io.modelcontextprotocol.sdk</groupId>
      <artifactId>mcp</artifactId>
      <version>${mcp.sdk.version}</version>
    </dependency>

    <!-- 嵌入式 Tomcat 承载 Streamable HTTP 的 Jakarta Servlet 传输 -->
    <dependency>
      <groupId>org.apache.tomcat.embed</groupId>
      <artifactId>tomcat-embed-core</artifactId>
      <version>${tomcat.version}</version>
    </dependency>
    <dependency>
      <groupId>jakarta.servlet</groupId>
      <artifactId>jakarta.servlet-api</artifactId>
      <version>6.1.0</version>
      <scope>provided</scope>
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
          <mainClass>com.example.agent.x01.Main</mainClass>
        </configuration>
      </plugin>
    </plugins>
  </build>
</project>
```

### 3.1 本地工具服务

`LocalToolService` 是纯 Java、可单测的业务层；MCP handler 只做协议适配和参数转换：

```java
package com.example.agent.x01;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 本地业务工具服务：演示 MCP 服务端暴露的不是“神秘能力”，而是已有 Java 代码经过参数校验后的能力。
 * 这里全部在内存中（无数据库/无网络），包括只读的文档搜索/读取与一个低风险的内存工单创建。
 */
public final class LocalToolService {

    public record Doc(String id, String title, String content) {
    }

    public record Ticket(long id, String title, String severity, String detail) {
    }

    private final Map<String, Doc> docs = new LinkedHashMap<>();
    private final List<Ticket> tickets = new ArrayList<>();
    private long nextTicketId = 1;

    public LocalToolService() {
        addDoc("d01", "MCP 服务端入门",
                "MCP 服务端把本地工具通过 JSON-RPC 暴露给客户端：initialize 协商能力，tools/list 描述工具，tools/call 执行并返回 content。");
        addDoc("d02", "stdio 传输",
                "stdio 模式通过标准输入读取换行分隔的 JSON-RPC 消息，标准输出写响应；日志必须写 stderr，不能污染 stdout。");
        addDoc("d03", "Streamable HTTP 传输",
                "Streamable HTTP 通过 HTTP 端点承载 JSON-RPC，可使用 SSE 流返回响应，并用会话 ID 保持上下文；需要校验 Host/Origin 并做好认证。");
        addDoc("d04", "安全护栏",
                "暴露给 Agent 的工具必须限制参数范围与能力边界；读取类工具只读，写操作需要鉴权、审计，必要时接入人工审批。");
        addDoc("d05", "工具描述与 Schema",
                "工具名称、描述、inputSchema 与 annotations 是模型选择工具的重要依据；它们只是提示，服务端仍必须自己校验参数。");
    }

    public List<Doc> searchDocs(String query, Integer maxResults) {
        if (query == null || query.isBlank() || query.length() > 100) {
            throw new IllegalArgumentException("query 必须是 1..100 字符的非空字符串");
        }
        int limit = maxResults == null ? 3 : maxResults;
        if (limit < 1 || limit > 5) {
            throw new IllegalArgumentException("maxResults 必须在 1..5 之间");
        }
        String normalized = query.trim().toLowerCase(Locale.ROOT);
        return docs.values().stream()
                .filter(doc -> (doc.title() + "\n" + doc.content()).toLowerCase(Locale.ROOT).contains(normalized))
                .sorted(Comparator.comparing(doc -> doc.id()))
                .limit(limit)
                .toList();
    }

    public Doc getDoc(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("id 不能为空");
        }
        Doc doc = docs.get(id.trim());
        if (doc == null) {
            throw new IllegalArgumentException("文档不存在: " + id);
        }
        return doc;
    }

    public Ticket createTicket(String title, String severity, String detail) {
        if (title == null || title.isBlank() || title.length() > 80) {
            throw new IllegalArgumentException("title 必须是 1..80 字符的非空字符串");
        }
        String normalizedSeverity = severity == null ? "" : severity.trim().toLowerCase(Locale.ROOT);
        if (!normalizedSeverity.equals("low") && !normalizedSeverity.equals("medium")
                && !normalizedSeverity.equals("high")) {
            throw new IllegalArgumentException("severity 只能是 low、medium 或 high");
        }
        String normalizedDetail = detail == null ? "" : detail;
        if (normalizedDetail.length() > 500) {
            throw new IllegalArgumentException("detail 最多 500 字符");
        }
        Ticket ticket = new Ticket(nextTicketId++, title.trim(), normalizedSeverity, normalizedDetail);
        tickets.add(ticket);
        return ticket;
    }

    public List<Ticket> tickets() {
        return List.copyOf(tickets);
    }

    public List<Doc> allDocs() {
        return List.copyOf(docs.values());
    }

    private void addDoc(String id, String title, String content) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(content, "content");
        docs.put(id, new Doc(id, title, content));
    }
}
```

### 3.2 Host / Origin 校验

Streamable HTTP 的新入口需要防本地扫描、DNS rebinding 与浏览器跨站调用；示例实现一个 `ServerHttpHeaderValidator`：

```java
package com.example.agent.x01;

import java.util.List;
import java.util.Locale;

import io.modelcontextprotocol.server.transport.HeaderAccessor;
import io.modelcontextprotocol.server.transport.ServerHttpHeaderValidator;
import io.modelcontextprotocol.server.transport.ServerTransportSecurityException;

/**
 * Streamable HTTP 的本机来源校验：
 * - Host 仅允许 localhost / 127.0.0.1 / [::1]（可选端口），降低 DNS rebinding 风险；
 * - Origin 存在时必须来自本机 http(s) 来源，避免浏览器跨站页面调用本地 MCP 服务；
 * - 生产还要在网关/过滤链加入真实认证（OAuth/Bearer/API Key），本类不是认证机制。
 */
public final class LocalOnlyHttpValidator implements ServerHttpHeaderValidator {

    public static final LocalOnlyHttpValidator INSTANCE = new LocalOnlyHttpValidator();

    private static final String LOCAL_HOST_REGEX =
            "^(localhost|127\\.0\\.0\\.1|\\[::1\\])(:\\d{1,5})?$";

    public LocalOnlyHttpValidator() {
    }

    @Override
    public void validate(HeaderAccessor headers) throws ServerTransportSecurityException {
        List<String> hosts = headers.getHeader("Host");
        if (hosts == null || hosts.isEmpty() || hosts.get(0) == null || hosts.get(0).isBlank()) {
            throw new ServerTransportSecurityException(421, "缺少 Host 请求头");
        }
        String host = hosts.get(0).trim().toLowerCase(Locale.ROOT);
        if (!validHost(host)) {
            throw new ServerTransportSecurityException(421, "Host 仅允许本机地址: " + host);
        }
        List<String> origins = headers.getHeader("Origin");
        if (origins != null && !origins.isEmpty()) {
            String origin = origins.get(0) == null ? "" : origins.get(0).trim().toLowerCase(Locale.ROOT);
            if (!validOrigin(origin)) {
                throw new ServerTransportSecurityException(403, "Origin 仅允许本机来源: " + origin);
            }
        }
    }

    public static boolean validHost(String host) {
        if (host == null || !host.matches(LOCAL_HOST_REGEX)) {
            return false;
        }
        int colon = host.lastIndexOf(':');
        if (colon < 0 || host.startsWith("[") && colon < host.indexOf(']')) {
            return true;
        }
        // 对 [::1]:port 与 host:port 都取最后一个冒号后的端口
        String portPart = host.substring(colon + 1);
        if (host.startsWith("[") && host.endsWith("]")) {
            return true;
        }
        if (!portPart.matches("\\d{1,5}")) {
            return false;
        }
        int port = Integer.parseInt(portPart);
        return port >= 1 && port <= 65535;
    }

    private static boolean validOrigin(String origin) {
        if (origin.startsWith("http://")) {
            return validHost(origin.substring("http://".length()));
        }
        if (origin.startsWith("https://")) {
            return validHost(origin.substring("https://".length()));
        }
        return false;
    }
}
```

### 3.3 用 SDK 构建工具规格

`DemoMcpServer` 用 `Tool.builder`、`ToolAnnotations.builder`、`SyncToolSpecification.builder` 注册 3 个工具，并分别提供 stdio 与 Streamable HTTP 的 `McpSyncServer` 构建入口：

```java
package com.example.agent.x01;

import java.io.InputStream;
import java.io.OutputStream;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.ServerCapabilities;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import io.modelcontextprotocol.spec.McpSchema.ToolAnnotations;

/**
 * 把 LocalToolService 暴露为 3 个 MCP 工具：
 * - search_docs（只读、幂等）
 * - get_doc（只读、幂等）
 * - create_ticket（内存写；非幂等；仅演示参数校验与工具错误）
 *
 * 使用 MCP Java SDK 2.2.1 的同步服务端 API。工具 schema/annotations 是给模型与客户端的提示，
 * 服务端仍必须在每个 handler 内校验参数并限制副作用。
 */
public final class DemoMcpServer {

    public static final String SERVER_NAME = "java-agent-x01-local-tools";
    public static final String SERVER_VERSION = "1.0.0";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);

    private final LocalToolService service;

    public DemoMcpServer(LocalToolService service) {
        this.service = service;
    }

    /** stdio 服务端：默认读写 System.in/System.out；stdout 仅允许协议消息。 */
    public McpSyncServer buildStdio(InputStream in, OutputStream out) {
        StdioServerTransportProvider provider = new StdioServerTransportProvider(
                McpJsonDefaults.getMapper(), in, out);
        return McpServer.sync(provider)
                .serverInfo(SERVER_NAME, SERVER_VERSION)
                .capabilities(ServerCapabilities.builder().tools(false).build())
                .tools(toolSpecifications())
                .requestTimeout(REQUEST_TIMEOUT)
                .build();
    }

    /** Streamable HTTP 服务端：由 Servlet 容器承载（本示例使用嵌入式 Tomcat）。 */
    public McpSyncServer buildStreamableHttp(HttpServletStreamableServerTransportProvider provider) {
        return McpServer.sync(provider)
                .serverInfo(SERVER_NAME, SERVER_VERSION)
                .capabilities(ServerCapabilities.builder().tools(false).build())
                .tools(toolSpecifications())
                .requestTimeout(REQUEST_TIMEOUT)
                .build();
    }

    public List<McpServerFeatures.SyncToolSpecification> toolSpecifications() {
        return List.of(searchDocsTool(), getDocTool(), createTicketTool());
    }

    private McpServerFeatures.SyncToolSpecification searchDocsTool() {
        Map<String, Object> schema = objectSchema(
                Map.of(
                        "query", Map.of("type", "string", "description", "要搜索的关键词，1..100 字符",
                                "minLength", 1, "maxLength", 100),
                        "maxResults", Map.of("type", "integer", "description", "最多返回条数，1..5，默认 3",
                                "minimum", 1, "maximum", 5, "default", 3)),
                List.of("query"));
        Tool tool = Tool.builder("search_docs", schema)
                .title("搜索本地文档")
                .description("在本地内存文档库中按关键词搜索，返回匹配文档的 id 与标题。只读、无副作用。")
                .annotations(ToolAnnotations.builder()
                        .title("搜索本地文档")
                        .readOnlyHint(true)
                        .destructiveHint(false)
                        .idempotentHint(true)
                        .openWorldHint(false)
                        .build())
                .build();
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> {
                    try {
                        Map<String, Object> args = checkedArguments(request, List.of("query", "maxResults"));
                        String query = requireString(args, "query");
                        Integer maxResults = optionalInteger(args, "maxResults");
                        List<LocalToolService.Doc> docs = service.searchDocs(query, maxResults);
                        if (docs.isEmpty()) {
                            return textResult("未找到匹配文档（query=" + query + "）", false);
                        }
                        StringBuilder out = new StringBuilder("找到 " + docs.size() + " 篇文档：\n");
                        for (LocalToolService.Doc doc : docs) {
                            out.append("- ").append(doc.id()).append(" | ").append(doc.title()).append('\n');
                        }
                        return textResult(out.toString().stripTrailing(), false);
                    } catch (IllegalArgumentException e) {
                        return textResult("参数/业务错误: " + e.getMessage(), true);
                    }
                })
                .build();
    }

    private McpServerFeatures.SyncToolSpecification getDocTool() {
        Map<String, Object> schema = objectSchema(
                Map.of("id", Map.of("type", "string", "description", "文档 id，例如 d01",
                        "minLength", 1, "maxLength", 32)),
                List.of("id"));
        Tool tool = Tool.builder("get_doc", schema)
                .title("读取本地文档")
                .description("按文档 id 读取完整内容。只读、无副作用；未知 id 会返回工具错误。")
                .annotations(ToolAnnotations.builder()
                        .title("读取本地文档")
                        .readOnlyHint(true)
                        .destructiveHint(false)
                        .idempotentHint(true)
                        .openWorldHint(false)
                        .build())
                .build();
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> {
                    try {
                        Map<String, Object> args = checkedArguments(request, List.of("id"));
                        LocalToolService.Doc doc = service.getDoc(requireString(args, "id"));
                        return textResult("[" + doc.id() + "] " + doc.title() + "\n" + doc.content(), false);
                    } catch (IllegalArgumentException e) {
                        return textResult("参数/业务错误: " + e.getMessage(), true);
                    }
                })
                .build();
    }

    private McpServerFeatures.SyncToolSpecification createTicketTool() {
        Map<String, Object> schema = objectSchema(
                Map.of(
                        "title", Map.of("type", "string", "description", "工单标题，1..80 字符",
                                "minLength", 1, "maxLength", 80),
                        "severity", Map.of("type", "string", "description", "严重级别",
                                "enum", List.of("low", "medium", "high")),
                        "detail", Map.of("type", "string", "description", "补充说明，最多 500 字符",
                                "maxLength", 500)),
                List.of("title", "severity"));
        Tool tool = Tool.builder("create_ticket", schema)
                .title("创建工单（内存）")
                .description("在内存中创建一张演示工单并返回工单号。非幂等写操作；生产环境应加鉴权、审计与审批，本示例仅用于演示工具错误与注解。")
                .annotations(ToolAnnotations.builder()
                        .title("创建工单（内存）")
                        .readOnlyHint(false)
                        .destructiveHint(false)
                        .idempotentHint(false)
                        .openWorldHint(false)
                        .build())
                .build();
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> {
                    try {
                        Map<String, Object> args = checkedArguments(request,
                                List.of("title", "severity", "detail"));
                        LocalToolService.Ticket ticket = service.createTicket(
                                requireString(args, "title"),
                                requireString(args, "severity"),
                                optionalString(args, "detail"));
                        return textResult("已创建工单 T-" + ticket.id() + "（" + ticket.severity()
                                + "）：" + ticket.title(), false);
                    } catch (IllegalArgumentException e) {
                        return textResult("参数/业务错误: " + e.getMessage(), true);
                    }
                })
                .build();
    }

    private static Map<String, Object> objectSchema(Map<String, Object> properties,
                                                    List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", required);
        schema.put("additionalProperties", false);
        return schema;
    }

    private static Map<String, Object> checkedArguments(CallToolRequest request,
                                                        List<String> allowedKeys) {
        Map<String, Object> args = request.arguments() == null ? Map.of() : request.arguments();
        for (String key : args.keySet()) {
            if (!allowedKeys.contains(key)) {
                throw new IllegalArgumentException("不支持的参数: " + key);
            }
        }
        return args;
    }

    private static String requireString(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException(key + " 必须是非空字符串");
        }
        return text;
    }

    private static String optionalString(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw new IllegalArgumentException(key + " 必须是字符串");
        }
        return text;
    }

    private static Integer optionalInteger(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value == null) {
            return null;
        }
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException(key + " 必须是整数");
        }
        double asDouble = number.doubleValue();
        if (asDouble != Math.rint(asDouble) || asDouble < Integer.MIN_VALUE
                || asDouble > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(key + " 必须是整数");
        }
        return number.intValue();
    }

    private static CallToolResult textResult(String text, boolean error) {
        return CallToolResult.builder()
                .content(List.of(TextContent.builder(text).build()))
                .isError(error)
                .build();
    }
}
```

### 3.4 嵌入式 Tomcat 承载 Streamable HTTP

```java
package com.example.agent.x01;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider;
import org.apache.catalina.Context;
import org.apache.catalina.Wrapper;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.startup.Tomcat;

/**
 * 嵌入式 Tomcat 承载 MCP Streamable HTTP 端点 /mcp。
 * 只监听回环地址，校验 Host/Origin；示例无认证，不能直接暴露到公网。
 */
public final class EmbeddedMcpHttpServer implements AutoCloseable {

    public static final String DEFAULT_HOST = "127.0.0.1";
    public static final int DEFAULT_PORT = 8080;
    public static final String ENDPOINT = "/mcp";

    private final Tomcat tomcat;
    private final McpSyncServer mcpServer;
    private final String host;
    private final int port;
    private final Path baseDir;
    private final AtomicBoolean closed = new AtomicBoolean();

    private EmbeddedMcpHttpServer(Tomcat tomcat, McpSyncServer mcpServer,
                                  String host, int port, Path baseDir) {
        this.tomcat = tomcat;
        this.mcpServer = mcpServer;
        this.host = host;
        this.port = port;
        this.baseDir = baseDir;
    }

    public static EmbeddedMcpHttpServer start(String host, int port, LocalToolService service)
            throws Exception {
        Objects.requireNonNull(service, "service");
        String bindHost = (host == null || host.isBlank()) ? DEFAULT_HOST : host.trim();
        if (!bindHost.equals("127.0.0.1") && !bindHost.equals("localhost")) {
            throw new IllegalArgumentException("X1 示例只允许监听回环地址（127.0.0.1 或 localhost）");
        }
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("port 必须在 0..65535 之间（0 表示随机端口）");
        }

        HttpServletStreamableServerTransportProvider transportProvider =
                HttpServletStreamableServerTransportProvider.builder()
                        .mcpEndpoint(ENDPOINT)
                        .keepAliveInterval(Duration.ofSeconds(30))
                        .httpHeaderValidator(LocalOnlyHttpValidator.INSTANCE)
                        .build();

        McpSyncServer server = new DemoMcpServer(service).buildStreamableHttp(transportProvider);
        Path baseDir = Files.createTempDirectory("x01-mcp-tomcat-");
        Tomcat tomcat = new Tomcat();
        tomcat.setBaseDir(baseDir.toString());
        tomcat.setPort(port);
        tomcat.setHostname("localhost");
        Connector connector = tomcat.getConnector();
        connector.setProperty("address", bindHost);
        connector.setAsyncTimeout(30_000);
        Context context = tomcat.addContext("", baseDir.toString());
        Wrapper wrapper = context.createWrapper();
        wrapper.setName("mcpServlet");
        wrapper.setServlet(transportProvider);
        wrapper.setLoadOnStartup(1);
        wrapper.setAsyncSupported(true);
        context.addChild(wrapper);
        context.addServletMappingDecoded("/*", "mcpServlet");

        try {
            tomcat.start();
        } catch (Exception e) {
            try {
                server.closeGracefully();
            } catch (RuntimeException suppressed) {
                e.addSuppressed(suppressed);
            }
            try {
                tomcat.stop();
                tomcat.destroy();
            } catch (Exception suppressed) {
                e.addSuppressed(suppressed);
            }
            deleteRecursively(baseDir);
            throw e;
        }
        int actualPort = connector.getLocalPort();
        return new EmbeddedMcpHttpServer(tomcat, server, bindHost, actualPort, baseDir);
    }

    public String endpointUrl() {
        return "http://" + host + ":" + port + ENDPOINT;
    }

    public int port() {
        return port;
    }

    /** 阻塞直到 Tomcat 停止（Main 使用）。 */
    public void await() {
        tomcat.getServer().await();
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        try {
            mcpServer.closeGracefully();
        } catch (RuntimeException ignored) {
            // 关闭阶段不再抛出：继续停止容器
        }
        try {
            tomcat.stop();
        } catch (Exception ignored) {
            // 容器可能尚未完全启动
        }
        try {
            tomcat.destroy();
        } catch (Exception ignored) {
            // best effort
        }
        deleteRecursively(baseDir);
    }

    private static void deleteRecursively(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // 清理失败不影响服务退出
                }
            });
        } catch (IOException ignored) {
            // best effort
        }
    }
}
```

### 3.5 入口与 stdio 包装脚本

```java
package com.example.agent.x01;

import java.io.InputStream;
import java.io.OutputStream;

import io.modelcontextprotocol.server.McpSyncServer;

/**
 * X1 入口：
 * - 默认 --http：启动嵌入式 Tomcat 的 Streamable HTTP 服务（/mcp），日志写 stderr；
 * - --stdio：stdio 传输，stdout 只输出换行分隔的 JSON-RPC，绝不能打印业务日志；
 * - --port / --host 仅用于 HTTP（host 只允许回环地址）。
 */
public final class Main {

    private static final String USAGE = """
            用法：
              mvn -q -o -DskipTests -pl x01-mcp-server -am package exec:java -Dexec.args="--http --port 8080"
              mvn -q -o -DskipTests -pl x01-mcp-server -am package exec:java -Dexec.args="--stdio"

            参数：
              --http             启动 Streamable HTTP（默认）；端点 /mcp
              --stdio            启动 stdio 传输（MCP 客户端用 stdin/stdout 驱动）
              --host <host>      HTTP 监听地址，默认 127.0.0.1，仅允许 127.0.0.1/localhost
              --port <port>      HTTP 端口，默认 8080；0 表示随机端口
              --help             打印本说明

            示例工具：search_docs、get_doc、create_ticket（内存示例；无认证，仅本机）。
            """;

    private Main() {
    }

    public static void main(String[] args) throws Exception {
        if (args == null) {
            args = new String[0];
        }
        String mode = "http";
        String host = EmbeddedMcpHttpServer.DEFAULT_HOST;
        int port = EmbeddedMcpHttpServer.DEFAULT_PORT;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--http" -> mode = "http";
                case "--stdio" -> mode = "stdio";
                case "--host" -> {
                    if (i + 1 >= args.length) {
                        usageError("--host 缺少值");
                    }
                    host = args[++i];
                }
                case "--port" -> {
                    if (i + 1 >= args.length) {
                        usageError("--port 缺少值");
                    }
                    try {
                        port = Integer.parseInt(args[++i]);
                    } catch (NumberFormatException e) {
                        usageError("--port 必须是整数");
                    }
                }
                case "--help", "-h" -> {
                    System.out.print(USAGE);
                    return;
                }
                default -> usageError("未知参数: " + args[i]);
            }
        }
        if ("stdio".equals(mode)) {
            startStdio(System.in, System.out);
            return;
        }
        EmbeddedMcpHttpServer server = EmbeddedMcpHttpServer.start(host, port, new LocalToolService());
        Runtime.getRuntime().addShutdownHook(new Thread(server::close, "x01-mcp-shutdown"));
        System.err.println("[x01-mcp-server] Streamable HTTP 已启动：" + server.endpointUrl());
        System.err.println("[x01-mcp-server] 工具：search_docs、get_doc、create_ticket（仅本机示例，无认证）");
        server.await();
    }

    /** stdio 模式：stdout 只给 MCP 协议；启动提示写 stderr。 */
    public static McpSyncServer startStdio(InputStream in, OutputStream out) {
        System.err.println("[x01-mcp-server] stdio 模式就绪（stdout 只写 JSON-RPC）");
        return new DemoMcpServer(new LocalToolService()).buildStdio(in, out);
    }

    private static void usageError(String message) {
        System.err.println("[x01-mcp-server] " + message);
        System.err.println(USAGE);
        System.exit(2);
    }
}
```

stdio 客户端要求被启动进程的 stdout 绝对干净；Maven 自身输出可能在 stdout，因此用脚本把构建输出重定向到 stderr，再 `exec java ... --stdio`：

```bash
#!/usr/bin/env bash
# 供 MCP 客户端以 stdio 方式启动 X1 服务端：构建/取类路径的输出全部重定向到 stderr，
# stdout 只留给 MCP JSON-RPC；首次运行如离线缓存不完整会自动联网解析依赖。
set -euo pipefail
MODULE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$MODULE_DIR"

if ! mvn -q -o -DskipTests package dependency:build-classpath \
    -Dmdep.outputFile=target/classpath.txt >&2; then
  mvn -q -DskipTests package dependency:build-classpath \
    -Dmdep.outputFile=target/classpath.txt >&2
fi

exec java -cp "target/classes:$(cat target/classpath.txt)" \
  com.example.agent.x01.Main --stdio
```

### 3.6 运行与配置

```bash
# 在 demos/ 目录（首次需联网解析 MCP SDK/Tomcat 依赖；之后可 -o）
mvn -q -o test

# 只跑 X1 的 6 个测试
mvn -q -o -pl x01-mcp-server test

# Streamable HTTP：默认 127.0.0.1:8080/mcp
mvn -q -o -DskipTests -pl x01-mcp-server -am package exec:java
mvn -q -o -DskipTests -pl x01-mcp-server -am package exec:java -Dexec.args="--http --port 8080"

# 查看参数
mvn -q -o -DskipTests -pl x01-mcp-server -am package exec:java -Dexec.args="--help"
```

MCP 客户端配置：

- **Streamable HTTP**：URL `http://127.0.0.1:8080/mcp`；
- **stdio**：command 填 `run-stdio.sh` 的绝对路径（客户端可能不继承你的工作目录），args 为空；或自行用 `java -cp ... com.example.agent.x01.Main --stdio`（README 给了命令）。

`run-stdio.sh` 首次离线失败会自动联网构建一次；之后每次使用 `mvn -q -o`。测试用真实客户端拉起它/直接拉起 `Main` 验证了输出洁净。

---

## 四、核心机制走读

### 4.1 SDK 版本、依赖与 API 选择

- **MCP Java SDK 2.2.1** 是写作时 Maven Central 上的最新稳定版（2026-12-22 查询）；`mcp` bundle = `mcp-core` + `mcp-json-jackson3`，自带 Jackson 3.1.9 与 `jackson-annotations` 2.21。
- SDK 2.2.1 的 `ProtocolVersions` 常量覆盖 `2024-11-05`、`2025-03-26`、`2025-06-18`、`2025-11-25`；Streamable HTTP 传输支持后三个，stdio 支持四个。协议版本由客户端 `initialize` 协商，不要自己写死字符串。
- 2.2.1 同时包含两套服务端 API：`io.modelcontextprotocol.server.*`（经典 `McpServer.sync`，官方 conformance servlet 使用）与 `io.modelcontextprotocol.modern.*`。本篇使用前者，因为教程要讲清稳定的协议生命周期；接入新规范前再看官方文档与迁移说明。
- **为什么 X1 不依赖 agent-core**：MCP SDK 的 Jackson 3 会引用 Jackson 2 的 `jackson-annotations` 2.21 类（如 `JsonSerializeAs`）。最初 X1 依赖了 `agent-core`，后者带 Jackson 2.19.2；Maven 解析到旧版 annotations 后，测试报 `NoClassDefFoundError: com/fasterxml/jackson/annotation/JsonSerializeAs`。X1 的业务服务是纯 Java，不需要 agent-core，去掉依赖即可；若嵌到已有 Jackson 2 项目，需在依赖树中把 annotations 对齐到 2.21（或评估 SDK 的 `mcp-json-jackson2` 绑定并统一版本）。

### 4.2 工具调用生命周期

![一次 MCP 工具调用的旅程](X1-MCPServer-figs/fig2-request-lifecycle.png)

以 `search_docs` 为例，真实客户端看到的是：

1. **initialize**：客户端发 `protocolVersion`、`capabilities`、`clientInfo`；服务端返回协商后的版本、`capabilities.tools` 与 `serverInfo`（`java-agent-x01-local-tools` / `1.0.0`）；
2. **notifications/initialized**：客户端确认；服务端不响应；
3. **tools/list**：返回 3 个工具。`search_docs` 的 `inputSchema` 是对象：`query`（字符串 1..100）、可选 `maxResults`（整数 1..5，默认 3），`required=["query"]`、`additionalProperties=false`；`annotations.readOnlyHint=true`、`idempotentHint=true`；
4. **tools/call**：客户端发送 `arguments`；SDK 反序列化为 `CallToolRequest.arguments()`（`Map<String,Object>`）；handler 再做 `checkedArguments`、类型检查、业务校验；
5. **结果**：成功返回 `CallToolResult(content=[TextContent], isError=false)`；业务错误（如未知文档、空参数、非法 severity）返回 `isError=true` 与可读文本；协议级问题（未知方法、非法 schema/消息）由 SDK 返回 JSON-RPC error。

**annotations 是提示不是权限**：`readOnlyHint=true` 不代表服务端可以不做校验，也不代表客户端可以跳过审批；示例中的 `create_ticket` 虽标为 `readOnlyHint=false`，仍然在内存里执行，生产必须用认证、授权与审批控制它。

### 4.3 工具设计：先最小化，再谈智能

三个工具的取舍：

- `search_docs`（只读、幂等）：输入只有关键词与条数上限，输出 id+标题，不返回整库；限制 `maxResults` 防止一次拉空上下文；
- `get_doc`（只读、幂等）：按 id 读取完整文档；未知 id 返回 `isError=true` 与“文档不存在”，让模型能调整参数而不是让整个服务端崩溃；
- `create_ticket`（写、非幂等）：参数校验严格（标题 ≤80、severity 枚举、detail ≤500），额外字段一律拒绝；只写内存 List，返回工单号。它演示了 JSON Schema 的 `enum/minLength/maxLength`、annotations 与“写工具”的行为，但**不是可上线工单系统**：没有认证、幂等键、持久化、审批与审计。

没有把文件读写、shell、数据库客户端直接做成 MCP 工具：MCP 解决的是“怎么把能力暴露给 Agent”，而不是“该不该把能力交给模型”。在真实项目里，优先暴露领域级、最小权限的工具（查订单、创建草稿、读指定知识库），而不是通用执行器。

### 4.4 stdio：stdout 洁净是第一条军规

`StdioServerTransportProvider(McpJsonDefaults.getMapper(), in, out)` 从输入流逐行读取 JSON-RPC 并写回输出流。工程上要守住：

1. **stdout 只能有协议消息**：任何 `System.out.println`、Maven 日志、Spring banner、Logback 默认 ConsoleAppender（默认写 stdout）都会破坏协议；启动提示与业务日志必须去 stderr 或文件；
2. **用包装脚本隔离 Maven**：`run-stdio.sh` 将 `mvn package dependency:build-classpath` 的输出重定向到 stderr，再 `exec java ... --stdio`；这样客户端看到的 stdout 只有 JSON-RPC；
3. **进程生命周期由客户端管理**：MCP 客户端 spawn 子进程，关闭时终止它；stdio 进程没有“监听端口”概念，也不会跨用户共享；
4. **继承启动者权限**：stdio 不是沙箱；以哪个用户运行，工具就有那个用户的文件/网络权限。示例不暴露 shell/任意文件，就是在缩小这个天然权限面；
5. **输入大小与日志**：SDK 有单行输入上限（默认 16MB）与错误处理；日志不要打印整段密钥/对话；发布时选一个输出到 stderr 的日志实现，并在 stdio 模式验证 stdout。

测试时我们用真实 `StdioClientTransport` 拉起 `Main --stdio` 子进程，完成 `initialize`、`tools/list`、`tools/call`；如果服务端 stdout 有额外输出，握手会直接失败。测试子进程类路径取 `surefire.test.class.path`，Java 路径取当前 JVM 的 `java.home`，不固定本机 JDK 安装位置（JDK 由 jenv 管理）。

### 4.5 Streamable HTTP：Servlet 端点与会话

![MCP 服务端上线前的边界清单](X1-MCPServer-figs/fig3-server-security.png)

`EmbeddedMcpHttpServer` 做的事：

- 构建 `HttpServletStreamableServerTransportProvider`：端点 `/mcp`、keep-alive 30s、自定义 `httpHeaderValidator`；SDK 默认单请求体上限 16MiB、空闲会话清理周期 30 分钟；
- 启动 Tomcat 11：`setPort(port)`（测试用 `0` 随机端口）、`connector.setProperty("address", "127.0.0.1")` 只绑回环、`wrapper.setServlet(transportProvider)`、`wrapper.setAsyncSupported(true)`、映射 `/*`；
- 用 `DemoMcpServer.buildStreamableHttp(provider)`（调用 `McpServer.sync(streamableProvider)` 的多会话重载）注册同一批工具；
- `endpointUrl()` 返回 `http://127.0.0.1:port/mcp`；关闭时 `mcpServer.closeGracefully()` + Tomcat stop/destroy + 清理临时 baseDir。

Streamable HTTP 的要点：

- **Host/Origin 校验**：`LocalOnlyHttpValidator` 检查 `Host` 必须是 `localhost`、`127.0.0.1`、`[::1]` 且端口合法（421 拒绝），存在 `Origin` 时必须为本机 http(s) 来源（403 拒绝）。这能挡住浏览器恶意页面与部分 DNS rebinding 场景；测试验证了跨站 Origin 返回 403、本机 Origin 返回 200；
- **认证不等于 Origin**：Origin 校验不是身份认证。生产必须在反向代理/Tomcat 过滤链加 OAuth/Bearer/API Key，按用户/租户授权工具，并审计调用；示例没有认证，因此启动必须只绑回环；
- **会话与状态**：Streamable HTTP 用会话维持交互；`sessionSweepInterval` 清理空闲会话；示例的工具状态（工单）在进程内存里，重启丢失；生产要持久化与幂等；
- **Tomcat 日志**：测试里 Tomcat 通过 JUL 输出不少 INFO/WARNING（正常关闭时线程清理提示等），这不影响协议；生产应接入统一日志、关闭无关泄漏告警或正确配置容器；
- **旧传输**：SDK 还保留旧的 HTTP+SSE 服务端传输（面向 `2024-11-05` 等），新客户端优先 Streamable HTTP；不要为兼容旧客户端同时暴露不必要的能力。

### 4.6 用真实客户端验收，而不是只测 handler

X1 新增 6 个测试（根聚合合计 166 个）：

- `LocalToolServiceTest`（2）：搜索/读取文档与参数边界；内存工单创建、枚举/长度校验与拒绝后不落库；
- `LocalOnlyHttpValidatorTest`（1）：Host/Origin 本机校验（421/403）、IPv6 `[::1]` 与端口边界；
- `McpHttpServerTest`（2）：嵌入式 Tomcat + 真实 `HttpClientStreamableHttpTransport` + `McpSyncClient`：initialize、listTools（3 个工具、annotations、schema）、callTool（搜索、读文档、创建工单、未知文档 `isError`）；跨站 Origin 403 与本机 Origin 200；
- `McpStdioServerTest`（1，40 秒超时）：通过 `StdioClientTransport` spawn `Main --stdio` 子进程并走完 initialize/listTools/callTool；验证 stdout 没有被日志污染。

为什么值得用真实客户端：handler 单测发现不了握手、工具装饰、stdio stdout 污染、会话与 HTTP 头部问题；`StdioServerTransportProvider` 与 Servlets 的行为只有跑起来才知道。测试全部离线（本机回环/本地子进程），不调用模型、不访问外网；首次构建需要从 Maven Central 下载依赖。

---

## 五、工程化与踩坑（Java 视角）

### 5.1 依赖与 JDK

- **Jackson 3 vs Jackson 2**：SDK 2.2.1 默认 bundle 带 Jackson 3.1.9，但 `mcp-core` 仍用 `com.fasterxml.jackson.core:jackson-annotations:2.21`（Jackson 3 的注解继续用 Jackson 2 annotations 包）。如果项目同时有旧版 `jackson-databind`（如 2.19.2），Maven 可能解析到旧 annotations，Jackson 3 初始化时报 `NoClassDefFoundError: JsonSerializeAs`。用 `mvn dependency:tree` 检查并显式对齐 2.21，或使用 SDK 的 `mcp-json-jackson2` 绑定并自行验证；
- **不要为了让示例“统一”而硬加重复的 Jackson 依赖**；依赖冲突要在构建期用 `dependency:tree`/`mvn -Dverbose` 查清，而不是等运行时；
- **JDK**：MCP Java SDK 2.2.1 是 Java 17 字节码（实测 class major 61）。本机 JDK 由 jenv 管理，默认 `17`；不要硬编码 `/Users/.../jdk` 路径；需要 JDK 21 时用 jenv 切换并验证 `java -version`；
- **SDK 版本锁定**：示例 POM 固定 `mcp.sdk.version=2.2.1`、Tomcat `11.0.30`；升级前先跑本地测试与真实客户端联调，并查看当前规范与 SDK 的发布说明；
- **经典 API 与 modern API 的名称空间不同**：不要混用两套 `McpSchema`/`McpServer` 导入；选一套并保持一致。

### 5.2 stdio 与进程

- stdout 不是日志出口：任何调试 `System.out.println` 都可能让客户端解析 JSON 失败；日志库配置要显式写 stderr（Logback 默认 ConsoleAppender 指向 System.out，这是常见坑）；
- 不要把 `mvn exec:java` 直接当作 stdio 客户端命令；Maven 自身的输出可能污染 stdout；包装脚本或直接 `java -cp` 更稳；
- stdio 服务端不要启动后台线程后立刻退出，也不要吞掉 EOF/关闭；客户端终止时清理资源；
- 输入/输出编码统一 UTF-8；超大参数会受 SDK/传输限制，业务层也要限制长度；
- stdio 继承环境变量与用户权限；不要在 stdout/stderr 打印带密钥的调试信息。

### 5.3 Streamable HTTP 与 Servlet 容器

- 绑定地址要显式设为回环；嵌入式 Tomcat 默认可能监听所有网卡，不能只靠防火墙；
- `Wrapper` 必须 `asyncSupported(true)`：MCP Streamable HTTP 会用异步/流式响应，不设置可能报异步不支持；
- 端口 `0` 实际端口要在 `start()` 后从 `connector.getLocalPort()` 取；不要在启动前写死；
- Servlet API 版本要对齐：Tomcat 11 + Jakarta Servlet 6.1；用错 javax/jakarta 包会运行期报错；
- Host/Origin 校验是浏览器/本机防护，不是认证；反向代理后要正确处理 Host/Origin 与代理头，避免把 `X-Forwarded-*` 当作可信来源；
- 会话在内存：重启丢失、多实例不共享；生产用共享存储/无状态工具/粘性会话需明确；空闲会话清理与资源上限要配置；
- 关闭流程：先 `closeGracefully` 再停容器；Tomcat 关闭日志里的线程告警通常来自 Reactor/NIO 线程池，演示环境可接受，生产应规范日志与生命周期；
- 示例没有 TLS；远程部署必须在网关终止 TLS，并限制请求大小/速率/并发。

### 5.4 工具与服务端安全

- Schema 只是协议描述；handler 必须重新校验类型、范围、额外字段；不要信任客户端一定会遵守 schema；
- 业务错误用 `isError=true` 的 `CallToolResult`，让模型可以读错误并调整参数；协议错误用 JSON-RPC error；不要把 Java 堆栈原样返回给模型；
- 工具错误信息不要泄露文件路径、SQL、密钥、内部主机名；日志内部可详细，但出口要脱敏；
- 写工具默认不是幂等的：需要幂等键、审批、审计与重放保护；示例的 `create_ticket` 只是内存演示，不要照搬成生产接口；
- 只暴露最小工具集；不要把 shell、任意文件、任意 SQL 直接包成 MCP 工具；需要时用 A9/A12 的沙箱、审批与白名单；
- 生产在工具 handler 外仍有 MCP 客户端/模型注入风险：返回值可能被其他 Agent 当作上下文，避免把不可信网页文本原样灌入系统提示。

### 5.5 常见坑速查

| 坑 | 现象 | 解法 |
|---|---|---|
| stdio stdout 被日志污染 | 客户端 JSON 解析失败/握手超时 | 所有日志/构建输出去 stderr；脚本 `exec java`；校验首行 JSON |
| Maven 直接跑 stdio | 协议流里混入 Maven 输出 | 包装脚本或 `java -cp`；Maven 输出重定向 |
| Jackson 3 缺 `JsonSerializeAs` | `NoClassDefFoundError` 初始化失败 | 对齐 `jackson-annotations` 2.21；查 `dependency:tree`；或独立模块 |
| 工具 schema 与参数类型不符 | 客户端参数反序列化失败 | 用 Map schema 与标准 JSON 类型；handler 转换数字/字符串并校验 |
| `annotations` 当权限 | 危险工具被自动执行 | annotations 仅提示；本地鉴权/审批/沙箱强制执行 |
| 业务错误抛异常 | 模型收到协议错误、无法调整参数 | 返回 `CallToolResult.isError=true` + 可读错误；协议错误才走 JSON-RPC error |
| HTTP 绑定所有网卡 | 本机工具被网络访问 | `address=127.0.0.1`；网关/防火墙；生产认证 |
| 未校验 Host/Origin | 浏览器跨站/本地扫描访问 `/mcp` | Host/Origin 白名单；仍要 OAuth/Bearer 认证 |
| Wrapper 未开异步 | Streamable HTTP 请求失败 | `wrapper.setAsyncSupported(true)`；Tomcat 11 + Servlet 6.1 |
| 端口 0 写死返回 0 | 测试连接失败 | `start()` 后取 `connector.getLocalPort()` |
| 只测 handler | 协议/传输问题漏测 | 真实 SDK 客户端 HTTP + stdio 子进程集成测试 |
| 写工具无幂等/审计 | 重试产生重复数据/无法追责 | 幂等键、持久化、审批、审计与限流 |
| SDK 升级未回归 | 新协议版本/API 变化失效 | 锁版本；读发布说明；运行集成测试与 conformance |

---

## 六、设计取舍与横向对比

| 场景/方案 | 优点 | 代价 | 建议 |
|---|---|---|---|
| **stdio** | 无需端口与证书、客户端拉起即用、进程隔离简单 | 单客户端/本机、stdout 极易污染、继承用户权限 | 桌面/IDE、本地开发工具、单机个人能力 |
| **Streamable HTTP** | 可多客户端、可远程部署、可走网关认证 | 需要 HTTP 服务与安全/会话/认证 | 团队共享服务、Web/远程接入；配合 TLS 与认证 |
| **旧 HTTP+SSE（2024-11-05）** | 兼容老客户端 | 旧协议、维护两套传输 | 只为必需的老客户端保留，新接入用 Streamable HTTP |
| **手写 JSON-RPC（A13 形状 lab）** | 理解协议形状、依赖少 | 认证/流式/边界/错误码都要自己维护 | 学习/面试可以；生产用 SDK |
| **SDK 经典 API（本篇）** | 与官方 conformance 示例一致，稳定生命周期清晰 | 需要了解 SDK 细节 | 生产新项目先确认 SDK 文档；必要时评估 modern API |
| **SDK `modern` 命名空间** | 面向更新的规范/实现 | 与经典 API 差异大，生态/示例较少 | 需要新规范能力时评估迁移，不混用 |
| **嵌入式 Tomcat** | 自包含、无需 Spring、便于测试随机端口 | 需要手动装配 servlet、日志/生命周期 | 独立 CLI/轻量服务；Spring Boot 项目可复用 Spring 集成 |
| **Spring Boot + Spring AI MCP** | 自动配置、与 Spring 安全/观测集成 | 依赖更重、版本联动 | 已有 Spring 生态的项目 |
| **只暴露只读工具** | 风险最低 | 无法完成写操作 | 先读后写：写工具接审批、幂等与审计 |
| **直接暴露通用 shell/文件工具** | 能力看似最强 | 权限面巨大、几乎无法审计 | 不要；改用领域化工具 + 沙箱（A12） |

核心判断：

1. **传输按部署场景选**：本机个人工具用 stdio，团队/远程用 Streamable HTTP；两者共用同一套工具规格，不要复制业务逻辑；
2. **协议交给 SDK，安全留给自己**：SDK 帮你处理 JSON-RPC 与会话，但认证、授权、Origin/Host、参数校验、审批与审计必须自己实现；
3. **工具越强，权限越要收窄**：先暴露只读、领域化、可验证的工具；写操作必须有幂等/审批/审计；
4. **没有真实客户端测试就不算完成**：handler 单测通过只是第一步；stdio stdout、HTTP 头、会话、工具错误都要用真实客户端验收。

---

## 七、动手练习与评估

### 练习 1：增加 `resources` 或 `prompts`

用 SDK 注册只读 `docs://{id}` 资源模板，实现 `resources/list` 与 `resources/read`，把本地文档通过 MCP Resources 暴露；或注册一个“故障排查模板” Prompt，测试客户端 `listResources/readResource` 或 `listPrompts/getPrompt`。注意资源 URI 校验与越权访问。

### 练习 2：让工具返回结构化结果

给 `search_docs` 增加 `outputSchema` 与 `structuredContent`（或新增返回 JSON 文本的 `search_docs_json`），测试客户端能同时拿到文本和结构化数据；比较纯文本 content 与结构化输出对 Agent 解析的影响。

### 练习 3：写工具加幂等键与审计

给 `create_ticket` 添加 `idempotencyKey`（唯一键复用已有工单）与持久化到文件；记录调用者、时间、参数摘要与结果到 stderr/审计文件（脱敏）；测试重复调用不产生重复工单。

### 练习 4：给 HTTP 入口加认证与限流

在 Tomcat 过滤链或反向代理增加 Bearer 校验，保护 `/mcp`（以及未来所有端点）；未携带/错误令牌返回 401；增加简单令牌桶限流；测试本机 Origin 合法但无 token 被拒、带 token 成功。注意认证要与会话绑定。

### 练习 5：真实 MCP 客户端联调

在支持 MCP 的桌面/IDE 客户端里配置两个服务：

- stdio：command 指向 `run-stdio.sh` 绝对路径；
- Streamable HTTP：先启动 `--http --port 8080`，再配置 URL `http://127.0.0.1:8080/mcp`。

测试 `search_docs`、`get_doc`、`create_ticket` 是否出现在工具列表并能被模型调用；观察客户端日志里的握手与工具调用。（不提交任何客户端配置里的密钥。）

### 练习 6：依赖对齐与全量回归

把 `agent-core` 加回 X1 POM，复现 Jackson annotations 冲突，再用 `dependencyManagement` 显式对齐 `jackson-annotations:2.21`（或改用 `mcp-json-jackson2` 并统一 Jackson 2 版本），确保 X1 + 全仓 `mvn -q -o test` 都通过；用 `mvn dependency:tree -Dverbose` 记录前后差异。

### 练习 7：运行官方 conformance 套件

按 [MCP Java SDK 仓库](https://github.com/modelcontextprotocol/java-sdk) 的说明，用 `npx @modelcontextprotocol/conformance` 对 `http://127.0.0.1:8080/mcp` 跑 server 套件（需要 Node/npx；首次联网）。记录未通过项与需要补齐的能力（本示例只实现了 tools，完整 conformance 需要更多 features，属于可选进阶）。

### 验收清单

- [ ] 根聚合 `mvn -q -o test` 通过（当前 166 个；X1 6 个）
- [ ] `mvn -q -o -pl x01-mcp-server test` 通过（HTTP + stdio 真实客户端测试）
- [ ] `--help` 正常输出；`--stdio` 首行输出是合法 JSON-RPC（stdout 无日志污染）
- [ ] `--http` 监听 `127.0.0.1:8080/mcp`（或指定端口），工具列表 3 个，annotations/schema 正确
- [ ] 跨站 Origin 403、非法 Host 421；合法本机请求成功
- [ ] 未知文档返回 `isError=true` 且文本可读；缺失/非法参数有明确错误
- [ ] 清楚示例无认证/无持久化/无旧 SSE；生产接入需补认证、TLS、幂等与审计
- [ ] 依赖树中 MCP SDK 2.2.1/Tomcat 11.0.30 固定，Jackson annotations 冲突已解决并记录

### 评估思路

- **协议与客户端兼容**：真实 MCP SDK 客户端（stdio 与 Streamable HTTP）完整走通；可选跑官方 conformance 套件；
- **安全**：Host/Origin 拒绝率、认证覆盖率、工具参数非法/额外字段拦截率、错误信息是否泄露内部细节、写工具幂等与审批覆盖；
- **可靠性**：握手成功率、工具错误后的可恢复率、服务关闭/重启、会话清理、内存与线程泄漏；
- **体验与成本**：stdio 启动耗时、HTTP 延迟与并发、日志量、工具返回体积、给模型上下文带来的 token 成本。

---

## 八、写在最后

X1 做的事不复杂：把一个本地 Java 服务通过官方 SDK 包成 MCP 服务端，同时跑通 stdio 与 Streamable HTTP，并用真实客户端验收。但几个细节决定了它是不是“玩具”：

- **传输选择正确**：stdio 的 stdout 洁净、HTTP 的 Host/Origin 与认证边界；
- **错误语义正确**：工具错误 `isError` 与协议错误分层，模型能理解并恢复；
- **工具面最小化**：只暴露领域级能力，不把 shell/任意文件当便捷入口；
- **测试真实**：客户端不是 mock，协议与传输问题在交付前暴露；
- **依赖可解释**：Jackson 3 与 Jackson 2 annotations 的冲突、SDK 版本锁定、jenv 管理的 JDK，都是可复现的工程问题。

系列最后一篇番外 **X2 · JDK 21 虚拟线程与结构化并发在 Agent 中的应用**，会讨论高并发工具调用、线程模型演进与 Java 并发 API 的取舍；开写前需要先用 jenv 切到 JDK 21 并确认环境（本地已有 21，但主线默认仍是 17）。

> 下一篇（番外）：**X2 · JDK 21 虚拟线程与结构化并发在 Agent 中的应用**
>
> 参考：[MCP 规范](https://modelcontextprotocol.io/specification/latest) · [MCP Java SDK 文档](https://java.sdk.modelcontextprotocol.io/latest/server/) · [MCP Java SDK 仓库](https://github.com/modelcontextprotocol/java-sdk)
>
> 系列总纲：[`00-系列总纲.md`](./00-系列总纲.md)
