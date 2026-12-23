package com.example.agent.core.llm;

import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SseParserTest {

    @Test
    void parsesMultilineDataCommentsAndEvents() throws Exception {
        String raw = ": keep-alive\r\n"
                + "event: delta\r\n"
                + "data: first line\r\n"
                + "data:second line\r\n"
                + "\r\n"
                + "data: no space\r\n"
                + "\r\n"
                + "data: tail-without-blank";
        List<SseParser.Event> events = new ArrayList<>();

        SseParser.parse(new StringReader(raw), events::add);

        assertEquals(3, events.size());
        assertEquals("delta", events.get(0).event());
        assertEquals("first line\nsecond line", events.get(0).data());
        assertEquals("message", events.get(1).event());
        assertEquals("no space", events.get(1).data());
        assertEquals("tail-without-blank", events.get(2).data());
    }

    @Test
    void ignoresCommentOnlyBlocksAndEmptyInput() throws Exception {
        List<SseParser.Event> events = new ArrayList<>();
        SseParser.parse(new StringReader(": comment\r\n\r\n: another\r\n"), events::add);
        assertTrue(events.isEmpty());

        SseParser.parse(new StringReader(""), events::add);
        assertTrue(events.isEmpty());
    }
}
