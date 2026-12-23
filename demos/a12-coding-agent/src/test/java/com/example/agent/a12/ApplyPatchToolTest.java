package com.example.agent.a12;

import com.example.agent.core.model.ToolCall;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApplyPatchToolTest {

    @TempDir
    Path temp;

    @Test
    void executesStructuredPatchAndReturnsRegistryErrorMessageOnFailure() throws Exception {
        Path root = Files.createDirectory(temp.resolve("repo"));
        Files.writeString(root.resolve("a.txt"), "old value");
        WorkspaceSandbox sandbox = new WorkspaceSandbox(root);
        ObjectMapper mapper = new ObjectMapper();
        ApplyPatchTool tool = new ApplyPatchTool(sandbox, mapper);
        ToolRegistry registry = new ToolRegistry(mapper);
        registry.register(tool);

        String okJson = """
                {"changes":[
                  {"path":"a.txt","oldText":"old value","newText":"new value"},
                  {"path":"created.txt","oldText":"","newText":"brand new"}
                ]}
                """;
        String result = registry.execute(new ToolCall("c1", "function",
                new ToolCall.Function("apply_patch", okJson)));
        assertTrue(result.startsWith("补丁已原子应用"), result);
        assertEquals("new value", Files.readString(root.resolve("a.txt")));
        assertEquals("brand new", Files.readString(root.resolve("created.txt")));

        String badJson = "{\"changes\":[{\"path\":\"created.txt\",\"oldText\":\"missing\",\"newText\":\"x\"}]}";
        String error = registry.execute(new ToolCall("c2", "function",
                new ToolCall.Function("apply_patch", badJson)));
        assertTrue(error.startsWith("ERROR:"), error);
        assertTrue(error.contains("未找到 oldText"), error);
        assertEquals("brand new", Files.readString(root.resolve("created.txt")));
    }
}
