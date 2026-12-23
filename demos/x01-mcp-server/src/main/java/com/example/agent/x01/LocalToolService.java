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
