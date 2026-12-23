package com.example.agent.x02;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConcurrencyDemoTest {

    @Test
    @Timeout(20)
    void mainDemoShowsVirtualAndStructuredFanOut() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(bytes, true, StandardCharsets.UTF_8);
        Main.run(out);
        String output = bytes.toString(StandardCharsets.UTF_8);

        assertTrue(output.contains("virtualThreadsSupported=true"), output);
        assertTrue(output.contains("sequential="), output);
        assertTrue(output.contains("virtual="), output);
        assertTrue(output.contains("orderPreserved=true"), output);
        assertTrue(output.contains("profile:virtual"), output);
        assertTrue(output.contains("structured-all=[profile:virtual, orders:virtual, risk:virtual, inventory:virtual]"), output);
        assertTrue(output.contains("first-success=fast-source"), output);
        assertFalse(output.contains("Exception"), output);
    }
}
