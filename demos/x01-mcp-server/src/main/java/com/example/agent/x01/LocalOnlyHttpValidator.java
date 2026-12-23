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
