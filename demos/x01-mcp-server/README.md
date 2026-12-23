# X1 · MCP 服务端开发（Java）

本模块对应系列番外 X1：用 **MCP Java SDK 2.2.1** 把本地 Java 工具暴露给任意 MCP 客户端，演示 **stdio** 与 **Streamable HTTP** 两种传输。它不依赖模型 Key，也不调用 LLM。

## 版本与依赖（2026-12-22 实测）

- JDK 17（jenv 默认 17.0.7；`java -version`）；Maven 3.9.9
- `io.modelcontextprotocol.sdk:mcp:2.2.1`（bundle：`mcp-core` + `mcp-json-jackson3`，内含 Jackson 3.1.9）
- `org.apache.tomcat.embed:tomcat-embed-core:11.0.30`（嵌入式 Servlet 容器承载 Streamable HTTP）
- `jakarta.servlet:jakarta.servlet-api:6.1.0`（`provided`）
- 协议版本：SDK 2.2.1 的 `ProtocolVersions` 覆盖 `2024-11-05 / 2025-03-26 / 2025-06-18 / 2025-11-25`；Streamable HTTP 传输支持 `2025-03-26 / 2025-06-18 / 2025-11-25`；stdio 支持四个版本。客户端会协商版本。
- 本模块**不依赖 `agent-core`**：MCP SDK 的 Jackson 3 会读取 Jackson 2 的 `jackson-annotations` 2.21（例如 `JsonSerializeAs`）；如果同时带 `agent-core` 的 Jackson 2.19.2 传递路径，Maven 可能解析到旧 annotations，运行时报 `NoClassDefFoundError: com/fasterxml/jackson/annotation/JsonSerializeAs`。独立模块可避免冲突；嵌入已有 Jackson 2 项目时需做依赖收敛（见下文“踩坑”）。

## 暴露的本地工具

| 工具 | 参数（inputSchema） | 行为 | annotations 提示 |
|---|---|---|---|
| `search_docs` | `query` 1..100 字符；`maxResults` 可选 1..5（默认 3） | 在内存文档库搜索，返回 id/标题 | readOnly=true, idempotent=true |
| `get_doc` | `id` | 读取文档；未知 id 返回 `CallToolResult.isError=true` | readOnly=true, idempotent=true |
| `create_ticket` | `title` 1..80；`severity` ∈ low/medium/high；`detail` 可选 ≤500 | 在内存中创建工单，返回工单号；非幂等写 | readOnly=false, idempotent=false |

所有参数由 handler 再次校验，拒绝额外字段；annotations 只是给客户端/模型的提示，**不是权限控制**。示例无认证、无持久化，不能直接暴露公网。

## HTTP 模式（Streamable HTTP）

```bash
# 在 demos/ 目录；默认监听 127.0.0.1:8080，端点 /mcp
mvn -q -o -DskipTests -pl x01-mcp-server -am package exec:java
# 或显式参数
mvn -q -o -DskipTests -pl x01-mcp-server -am package exec:java -Dexec.args="--http --port 8080"
```

- 端点：`http://127.0.0.1:8080/mcp`
- 启动日志写到 stderr；Tomcat / MCP SDK 日志使用 JUL/SLF4J（示例未附加日志实现）。
- Host/Origin 校验：`LocalOnlyHttpValidator` 仅允许 `localhost / 127.0.0.1 / [::1]`（可带端口）的 Host；若带 `Origin`，必须是本机 http(s) 来源，否则分别返回 421/403。跨站页面（DNS rebinding/浏览器 CORS 之外）请求被拒绝；生产还要加认证、TLS、限流与审计。
- 仅监听回环地址，不提供对外网卡绑定。

在 MCP 客户端中把服务器配置为 **Streamable HTTP** 类型，URL 填 `http://127.0.0.1:8080/mcp`。

## stdio 模式（供 MCP 客户端拉起）

stdio 模式下 **stdout 只写 JSON-RPC**，所有日志必须在 stderr；直接用 `mvn exec:java` 时 Maven 自身可能写 stdout，因此给了一个包装脚本：

```bash
# 让客户端把 command 指向（绝对路径更好）：
#   <repo>/demos/x01-mcp-server/run-stdio.sh
# args 留空；脚本内部 cd 到模块目录，离线构建类路径后 exec java ... Main --stdio
./run-stdio.sh
```

`run-stdio.sh` 优先使用 `mvn -q -o` 构建并写 `target/classpath.txt`，离线依赖缺失时自动尝试联网一次；Maven 输出全部转到 stderr。首次使用前可在 `demos/` 运行一次 `mvn -q -DskipTests -pl x01-mcp-server -am package`。

也可以自己组织干净命令：

```bash
# 在 demos/ 目录
mvn -q -o -DskipTests -pl x01-mcp-server package dependency:build-classpath \
  -Dmdep.outputFile=target/classpath.txt
java -cp "x01-mcp-server/target/classes:$(cat x01-mcp-server/target/classpath.txt)" \
  com.example.agent.x01.Main --stdio
```

`--help` 可打印参数说明（仅此模式把说明写到 stdout）。

## 离线测试（6 个）

```bash
cd demos
mvn -q -o test
# 或只跑 X1
mvn -q -o -pl x01-mcp-server test
```

- `LocalToolServiceTest`（2）：文档搜索/读取与参数边界；内存工单创建与校验
- `LocalOnlyHttpValidatorTest`（1）：Host/Origin 本机校验（421/403）
- `McpHttpServerTest`（2）：嵌入式 Tomcat + 真实 MCP SDK Streamable HTTP 客户端 initialize/listTools/callTool（正常、工具错误 `isError`）；跨站 Origin 403 与本机 Origin 200
- `McpStdioServerTest`（1）：子进程 stdio 服务端 + 真实 SDK stdio 客户端 initialize/listTools/callTool，验证 stdout 未被日志污染

## 实现结构

- `LocalToolService`：纯 Java 本地业务服务（文档 + 工单），不依赖 SDK；参数校验在此和 handler 双重执行
- `DemoMcpServer`：构建 3 个 `SyncToolSpecification`，注册 `McpServer.sync(...)`；提供 `buildStdio` 与 `buildStreamableHttp` 两个入口
- `EmbeddedMcpHttpServer`：嵌入式 Tomcat + `HttpServletStreamableServerTransportProvider`；随机端口（`--port 0`）、关闭清理、回环限定
- `LocalOnlyHttpValidator`：`ServerHttpHeaderValidator` 实现，Host/Origin 护栏
- `Main`：`--http`（默认）/ `--stdio` / `--host` / `--port` / `--help`

## 踩坑与边界

- **Jackson 3 与 Jackson 2 注释包冲突**：SDK 2.2.1 默认 bundle 需要 `jackson-annotations` 2.21；老项目若用 Jackson 2.19.x 的 `jackson-databind` 并把它带进 classpath，可能触发 `NoClassDefFoundError: com/fasterxml/jackson/annotation/JsonSerializeAs`。解决：给 SDK 路径显式对齐 `com.fasterxml.jackson.core:jackson-annotations:2.21`（或通过 BOM/Spring Boot 依赖管理统一），或评估换用 SDK 的 `mcp-json-jackson2` 绑定并验证版本兼容；本模块选择独立于 agent-core，避免冲突。
- **stdio 的 stdout 洁净**：任何启动 banner、Maven 输出、日志实现写 stdout 都会破坏协议；本模块用 `System.err` 和包装脚本确保。
- **MCP SDK 2.2.1 有两套服务端命名空间**：本模块使用经典 `io.modelcontextprotocol.server.*`（`McpServer.sync`、`McpServerFeatures.SyncToolSpecification`，与官方 conformance servlet 示例同一 API）；2.2.1 另有 `modern` 命名空间，接入前沿规范前请按官方文档选择。
- **工具错误 vs 协议错误**：业务校验失败返回 `CallToolResult.isError=true` 与可读文本；未知方法/非法 schema 等由 SDK 在协议层返回 JSON-RPC error。客户端与模型看到的语义不同。
- **Servlet 容器**：Streamable HTTP 需要 servlet 环境（本示例嵌入式 Tomcat 11）；Spring Boot/WebMVC 项目可用 Spring 集成或复用此模式。
- **生产安全**：示例无认证、无持久化、无速率限制；暴露到非本机前必须加 OAuth/Bearer 鉴权、TLS、CSRF/Origin/Host 防护、请求大小限制、审计、权限分级（读/写/危险操作审批），并避免在 MCP 工具中直接暴露任意 shell/文件系统。
