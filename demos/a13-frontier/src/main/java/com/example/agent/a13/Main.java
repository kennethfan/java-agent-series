package com.example.agent.a13;

import com.example.agent.a13.A2aTaskBoard.Artifact;
import com.example.agent.a13.A2aTaskBoard.TaskSnapshot;
import com.example.agent.a13.A2aTaskBoard.Message;
import com.example.agent.core.tool.Tool;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.PrintStream;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A13 离线演示入口：不访问网络、不需要 Key。
 * 依次打印 MCP 形状、A2A 任务状态机、AG-UI SSE+回放、多模态/Computer Use 护栏与基准卡。
 */
public class Main {

    public static void main(String[] args) throws Exception {
        run(new ObjectMapper(), System.out);
    }

    static void run(ObjectMapper mapper, PrintStream out) throws Exception {
        out.println("=== 1. MCP 形状：JSON-RPC 2.0 + ToolRegistry ===");
        ToolRegistry registry = new ToolRegistry(mapper).register(orderLookupTool(mapper));
        McpBridge mcp = new McpBridge(registry, mapper, "a13-frontier-demo", "0.1.0");

        ObjectNode initParams = (ObjectNode) mapper.readTree("""
                {"protocolVersion":"2025-06-18","capabilities":{},
                 "clientInfo":{"name":"a13-demo","version":"0.1.0"}}
                """);
        JsonNode init = mcp.handle(JsonRpc2.buildRequest(mapper,
                mapper.getNodeFactory().numberNode(1), "initialize", initParams));
        out.println("initialize: protocolVersion=" + init.path("result").path("protocolVersion").asText()
                + ", server=" + init.path("result").path("serverInfo").path("name").asText());
        out.println("tools: " + mcp.handle(JsonRpc2.buildRequest(mapper,
                        mapper.getNodeFactory().numberNode(2), "tools/list", mapper.createObjectNode()))
                .path("result").path("tools").toString());

        ObjectNode callParams = (ObjectNode) mapper.readTree(
                "{\"name\":\"lookup_order\",\"arguments\":{\"orderId\":\"ORD-1001\"}}");
        JsonNode called = mcp.handle(JsonRpc2.buildRequest(mapper,
                mapper.getNodeFactory().numberNode(3), "tools/call", callParams));
        out.println("tools/call: isError=" + called.path("result").path("isError").asBoolean()
                + ", text=" + called.path("result").path("content").get(0).path("text").asText());

        JsonNode notification = mcp.handle(JsonRpc2.buildNotification(mapper,
                "notifications/initialized", mapper.createObjectNode()));
        out.println("notification response=" + notification + "（应为 null）");
        JsonNode unknown = mcp.handle(JsonRpc2.buildRequest(mapper,
                mapper.getNodeFactory().numberNode(4), "resources/list", mapper.createObjectNode()));
        out.println("unknown method error=" + unknown.path("error").path("code").asInt()
                + " / " + unknown.path("error").path("message").asText());

        out.println("\n=== 2. A2A 形状：任务状态机 ===");
        A2aTaskBoard board = new A2aTaskBoard();
        TaskSnapshot first = board.sendMessage("ctx-refund", null,
                new Message("user", "我要退订单 ORD-1001"));
        out.println("sendMessage → " + first.taskId() + " state=" + first.state());
        TaskSnapshot waiting = board.requireInput(first.taskId(), "请提供订单号或支付凭证");
        out.println("requireInput → state=" + waiting.state()
                + ", messages=" + waiting.messages().size());
        TaskSnapshot resumed = board.sendMessage("ctx-refund", first.taskId(),
                new Message("user", "订单号 ORD-1001，已发货"));
        out.println("resume sendMessage → state=" + resumed.state()
                + ", messages=" + resumed.messages().size());
        TaskSnapshot completed = board.complete(first.taskId(),
                new Artifact("art-1", "refund-draft", "text/plain", "退款 199 元（待人工审批）"),
                "已生成退款草案，等待人工审批");
        out.println("complete → state=" + completed.state()
                + ", artifacts=" + completed.artifacts().size()
                + ", artifact=" + completed.artifacts().get(0).name());
        A2aTaskBoard.AgentCardDocument card = board.agentCard("https://example.invalid/agent-card.json");
        out.println("agentCard: " + card.name() + " · " + card.version()
                + " · skills=" + card.skills());

        out.println("\n=== 3. AG-UI 形状：SSE 事件与回放 ===");
        List<AgUiEvents.Event> events = AgUiEvents.sampleRun("run-1", "thread-1",
                List.of("正在查询 ", "订单 ORD-1001"), "tc-1", "lookup_order",
                "{\"orderId\":\"ORD-1001\"}");
        out.println("events: " + events.stream().map(AgUiEvents.Event::type)
                .collect(Collectors.joining(" → ")));
        AgUiEvents.RunView view = AgUiEvents.replay(events);
        out.println("replay: text=" + view.text() + ", finished=" + view.finished()
                + ", toolCalls=" + view.toolCalls());
        out.print(AgUiEvents.toSse(events, mapper));

        out.println("=== 4. 多模态 content parts + Computer Use 护栏 ===");
        ObjectNode multimodal = MultimodalContent.userMessage(mapper, "请看截图并点击按钮",
                List.of(MultimodalContent.ImagePart.of("image/png", "iVBORw0KGgo=")));
        out.println("multimodal: " + mapper.writeValueAsString(multimodal));
        ComputerUseGuard guard = new ComputerUseGuard(1920, 1080, 1000, 1000, 120,
                Set.of("ENTER", "TAB", "ESC", "CTRL+L"));
        ComputerUseGuard.PixelPoint point = guard.mapClick(500, 500);
        out.println("mapClick(500,500)@1000 → pixel=(" + point.x() + "," + point.y() + ")");
        out.println("validateKey(ctrl+l) → " + guard.validateKey("ctrl+l"));
        try {
            guard.mapClick(1000, 500);
        } catch (IllegalArgumentException e) {
            out.println("越界拒绝: " + e.getMessage());
        }

        out.println("\n=== 5. 基准卡片与 pass@k ===");
        for (BenchmarkCatalog.BenchmarkCard benchmark : BenchmarkCatalog.ALL) {
            out.println("- " + benchmark.id() + " | " + benchmark.name()
                    + " | metric=" + benchmark.primaryMetric());
        }
        out.println(String.format(Locale.ROOT, "pass@2 (n=10, c=3) = %.4f",
                PassAtK.estimate(10, 3, 2)));
    }

    private static Tool orderLookupTool(ObjectMapper mapper) {
        return new Tool() {
            @Override
            public String name() {
                return "lookup_order";
            }

            @Override
            public String description() {
                return "按订单号查询示例订单状态（本地内存示例数据）";
            }

            @Override
            public JsonNode parameters() {
                ObjectNode schema = mapper.createObjectNode();
                schema.put("type", "object");
                schema.putArray("required").add("orderId");
                ObjectNode properties = schema.putObject("properties");
                properties.putObject("orderId").put("type", "string")
                        .put("description", "订单号，例如 ORD-1001");
                return schema;
            }

            @Override
            public String execute(JsonNode arguments) {
                JsonNode orderId = arguments.get("orderId");
                if (orderId == null || !orderId.isTextual() || orderId.asText().isBlank()) {
                    throw new IllegalArgumentException("orderId 必须是非空字符串");
                }
                if ("ORD-1001".equals(orderId.asText())) {
                    return "订单 ORD-1001：已发货，金额 199 元（示例数据）";
                }
                return "未找到订单：" + orderId.asText();
            }
        };
    }
}
