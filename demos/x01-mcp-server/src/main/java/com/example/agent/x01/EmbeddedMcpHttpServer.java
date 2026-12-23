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
