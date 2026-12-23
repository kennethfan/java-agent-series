package com.example.agent.core.rag;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CitationValidatorTest {

    @Test
    void collectsValidAndInvalidCitations() {
        CitationValidator.CitationReport report = CitationValidator.validate(
                "退款见[1]，发货见[2][9]，重复[1]", 2);

        assertEquals(List.of(1, 2), report.cited());
        assertEquals(List.of(9), report.invalid());
        assertTrue(report.hasCitations());
        assertTrue(report.hasInvalid());
    }

    @Test
    void handlesNoCitationsAndZeroIndex() {
        CitationValidator.CitationReport empty = CitationValidator.validate("没有引用", 2);
        assertFalse(empty.hasCitations());
        assertFalse(empty.hasInvalid());

        CitationValidator.CitationReport zero = CitationValidator.validate("[0]", 2);
        assertEquals(List.of(0), zero.invalid());
    }
}
