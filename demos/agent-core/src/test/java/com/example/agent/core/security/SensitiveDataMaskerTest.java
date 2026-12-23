package com.example.agent.core.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SensitiveDataMaskerTest {

    private final SensitiveDataMasker masker = new SensitiveDataMasker();

    @Test
    void masksKnownSensitivePatterns() {
        String masked = masker.mask("手机 13800138000，邮箱 buyer@example.com，"
                + "身份证 11010519491231002X，key sk-demo-12345678");

        assertTrue(masked.contains("[REDACTED:phone]"));
        assertTrue(masked.contains("[REDACTED:email]"));
        assertTrue(masked.contains("[REDACTED:id_card]"));
        assertTrue(masked.contains("[REDACTED:api_key]"));
        assertFalse(masked.contains("13800138000"));
        assertFalse(masked.contains("buyer@example.com"));
        assertFalse(masked.contains("11010519491231002X"));
        assertFalse(masked.contains("sk-demo-12345678"));
    }

    @Test
    void preservesBenignTextAndHandlesNull() {
        assertEquals("订单 ORD-1001 已发货", masker.mask("订单 ORD-1001 已发货"));
        assertNull(masker.mask(null));
    }
}
