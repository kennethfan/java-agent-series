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
