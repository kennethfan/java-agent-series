package com.example.agent.a10;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class ReliabilityDemoTest {

    @Test
    void runsOfflineDemoFromStartToFinish() {
        assertDoesNotThrow(() -> Main.main(new String[0]));
    }
}
