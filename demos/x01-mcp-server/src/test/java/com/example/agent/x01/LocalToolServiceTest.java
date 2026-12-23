package com.example.agent.x01;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalToolServiceTest {

    private final LocalToolService service = new LocalToolService();

    @Test
    void searchesAndReadsLocalDocs() {
        List<LocalToolService.Doc> docs = service.searchDocs("MCP", null);
        assertTrue(docs.stream().anyMatch(doc -> doc.id().equals("d01")));
        assertTrue(docs.size() <= 3);
        assertEquals("d01", service.searchDocs("mcp", 1).get(0).id());
        assertTrue(service.searchDocs("不存在的关键词", 5).isEmpty());
        assertTrue(service.getDoc("d02").content().contains("stderr"));

        assertThrows(IllegalArgumentException.class, () -> service.searchDocs("", null));
        assertThrows(IllegalArgumentException.class, () -> service.searchDocs("x".repeat(101), null));
        assertThrows(IllegalArgumentException.class, () -> service.searchDocs("mcp", 0));
        assertThrows(IllegalArgumentException.class, () -> service.searchDocs("mcp", 6));
        assertThrows(IllegalArgumentException.class, () -> service.getDoc("missing"));
    }

    @Test
    void createsInMemoryTicketsWithValidation() {
        LocalToolService.Ticket ticket = service.createTicket("MCP 接入评审", "HIGH", "需要安全评审");
        assertEquals(1L, ticket.id());
        assertEquals("high", ticket.severity());
        assertEquals(1, service.tickets().size());

        assertThrows(IllegalArgumentException.class, () -> service.createTicket(" ", "low", null));
        assertThrows(IllegalArgumentException.class, () -> service.createTicket("x".repeat(81), "low", null));
        assertThrows(IllegalArgumentException.class, () -> service.createTicket("标题", "urgent", null));
        assertThrows(IllegalArgumentException.class,
                () -> service.createTicket("标题", "low", "x".repeat(501)));
        assertEquals(1, service.tickets().size());
    }
}
