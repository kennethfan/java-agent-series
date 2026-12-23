package com.example.agent.x01;

import io.modelcontextprotocol.server.transport.HeaderAccessor;
import io.modelcontextprotocol.server.transport.ServerTransportSecurityException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LocalOnlyHttpValidatorTest {

    private final LocalOnlyHttpValidator validator = new LocalOnlyHttpValidator();

    @Test
    void allowsOnlyLoopbackHostAndSameHostOrigin() {
        assertDoesNotThrow(() -> validator.validate(headers("Host", "127.0.0.1:8080", null, null)));
        assertDoesNotThrow(() -> validator.validate(headers("Host", "localhost:3000", "Origin", "http://localhost:3000")));
        assertDoesNotThrow(() -> validator.validate(headers("Host", "[::1]:9000", "Origin", "https://localhost:9000")));

        ServerTransportSecurityException missingHost = assertThrows(ServerTransportSecurityException.class,
                () -> validator.validate(headers(null, null, null, null)));
        assertEquals(421, missingHost.getStatusCode());

        ServerTransportSecurityException badHost = assertThrows(ServerTransportSecurityException.class,
                () -> validator.validate(headers("Host", "evil.example:8080", null, null)));
        assertEquals(421, badHost.getStatusCode());
        assertThrows(ServerTransportSecurityException.class,
                () -> validator.validate(headers("Host", "localhost.evil.example", null, null)));
        assertThrows(ServerTransportSecurityException.class,
                () -> validator.validate(headers("Host", "127.0.0.1:99999", null, null)));

        ServerTransportSecurityException badOrigin = assertThrows(ServerTransportSecurityException.class,
                () -> validator.validate(headers("Host", "127.0.0.1:8080", "Origin", "https://evil.example")));
        assertEquals(403, badOrigin.getStatusCode());
        assertThrows(ServerTransportSecurityException.class,
                () -> validator.validate(headers("Host", "127.0.0.1:8080", "Origin", "null")));
    }

    private static HeaderAccessor headers(String name1, String value1, String name2, String value2) {
        Map<String, List<String>> values = new LinkedHashMap<>();
        if (name1 != null && value1 != null) {
            values.put(name1.toLowerCase(Locale.ROOT), List.of(value1));
        }
        if (name2 != null && value2 != null) {
            values.put(name2.toLowerCase(Locale.ROOT), List.of(value2));
        }
        return new HeaderAccessor() {
            @Override
            public List<String> getHeader(String name) {
                return values.getOrDefault(name.toLowerCase(Locale.ROOT), new ArrayList<>());
            }

            @Override
            public List<String> getHeaderNames() {
                return List.copyOf(values.keySet());
            }
        };
    }
}
