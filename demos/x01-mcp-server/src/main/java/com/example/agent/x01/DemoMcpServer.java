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
