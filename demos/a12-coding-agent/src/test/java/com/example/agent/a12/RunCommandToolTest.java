package com.example.agent.a12;

import com.example.agent.core.security.SafeCommandRunner;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RunCommandToolTest {

    @TempDir
    Path temp;

    @Test
    void runsAllowlistedCommandWithoutShellAndRejectsOthers() throws Exception {
        Path root = Files.createDirectory(temp.resolve("repo"));
        SafeCommandRunner runner = new SafeCommandRunner(root, Set.of("/bin/echo"),
                Duration.ofSeconds(2), 200);
        RunCommandTool tool = new RunCommandTool(runner, new ObjectMapper());

        String output = tool.execute(new ObjectMapper().readTree(
                "{\"command\":[\"/bin/echo\",\"hello\",\";\",\"rm\",\"-rf\",\"/\"]}"));
        assertTrue(output.contains("exitCode=0"), output);
        assertTrue(output.contains("hello ; rm -rf /"), output);
        assertTrue(!Files.exists(root.resolve("pwned")));

        assertThrows(IllegalArgumentException.class, () -> tool.execute(
                new ObjectMapper().readTree("{\"command\":\"echo hi\"}")));
        assertThrows(SecurityException.class, () -> tool.execute(
                new ObjectMapper().readTree("{\"command\":[\"echo\",\"hi\"]}")));
        assertThrows(SecurityException.class, () -> tool.execute(
                new ObjectMapper().readTree("{\"command\":[\"/bin/sh\",\"-c\",\"echo hacked\"]}")));
    }
}
