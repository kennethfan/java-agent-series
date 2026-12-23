package com.example.agent.core.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SafeCommandRunnerTest {

    @TempDir
    Path workspace;

    @Test
    void runsAllowlistedCommandWithoutShellAndTruncatesOutput() throws Exception {
        SafeCommandRunner shortOutput = new SafeCommandRunner(workspace, Set.of("/bin/echo"),
                Duration.ofSeconds(2), 10);
        CommandResult truncated = shortOutput.run(
                List.of("/bin/echo", "a", ";", "touch", "pwned"));

        assertEquals(0, truncated.exitCode());
        assertEquals("a ; touch ", truncated.output());
        assertTrue(truncated.truncated());
        assertFalse(Files.exists(workspace.resolve("pwned")));

        SafeCommandRunner runner = new SafeCommandRunner(workspace, Set.of("/bin/echo"),
                Duration.ofSeconds(2), 100);
        CommandResult literal = runner.run(
                List.of("/bin/echo", "hello", ";", "rm", "-rf", "/"));

        assertEquals(0, literal.exitCode());
        assertFalse(literal.truncated());
        assertTrue(literal.output().contains("hello ; rm -rf /"));
    }

    @Test
    void rejectsCommandsOutsideAllowlistOrRelativePaths() {
        SafeCommandRunner runner = new SafeCommandRunner(workspace, Set.of("/bin/echo"),
                Duration.ofSeconds(2), 100);

        assertThrows(SecurityException.class,
                () -> runner.run(List.of("/bin/sh", "-c", "echo hacked")));
        assertThrows(SecurityException.class, () -> runner.run(List.of("echo", "hi")));
        assertThrows(IllegalArgumentException.class, () -> runner.run(List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new SafeCommandRunner(workspace, Set.of("echo"),
                        Duration.ofSeconds(1), 100));
    }

    @Test
    void killsOnTimeout() {
        SafeCommandRunner runner = new SafeCommandRunner(workspace, Set.of("/bin/sleep"),
                Duration.ofMillis(100), 100);

        CommandExecutionException ex = assertThrows(CommandExecutionException.class,
                () -> runner.run(List.of("/bin/sleep", "2")));
        assertTrue(ex.getMessage().contains("超时"));
    }
}
