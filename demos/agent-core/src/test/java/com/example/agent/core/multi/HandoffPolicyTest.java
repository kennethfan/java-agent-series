package com.example.agent.core.multi;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HandoffPolicyTest {

    @Test
    void allowsOnlyExplicitEdges() {
        HandoffPolicy policy = HandoffPolicy.builder()
                .allow("refund", "specialist")
                .build();

        assertTrue(policy.allows("refund", "specialist"));
        assertFalse(policy.allows("specialist", "refund"));
        assertFalse(policy.allows("a", "b"));
        assertFalse(policy.allows(null, "specialist"));
        assertFalse(policy.allows("refund", " "));
        assertThrows(IllegalArgumentException.class,
                () -> HandoffPolicy.builder().allow("a", "a"));
        assertThrows(IllegalArgumentException.class,
                () -> HandoffPolicy.builder().allow("", "b"));
    }
}
