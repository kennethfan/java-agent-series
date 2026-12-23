package com.example.agent.a12;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileToolsTest {

    @TempDir
    Path temp;

    @Test
    void readsWithPaginationAndWritesNestedFilesInsideSandbox() throws Exception {
        Path root = Files.createDirectory(temp.resolve("repo"));
        Files.writeString(root.resolve("lines.txt"), "line1\nline2\nline3\nline4\nline5\n");
        WorkspaceSandbox sandbox = new WorkspaceSandbox(root);
        FileTools tools = new FileTools(sandbox);

        String all = tools.readFile("lines.txt", null, null);
        assertTrue(all.contains("共 5 行"));
        assertTrue(all.contains("1 | line1"));
        assertTrue(all.contains("5 | line5"));

        String page = tools.readFile("lines.txt", 2, 2);
        assertTrue(page.contains("显示第 2-3 行"));
        assertTrue(page.contains("2 | line2"));
        assertTrue(page.contains("3 | line3"));
        assertTrue(!page.contains("line4"));
        assertTrue(page.contains("还有 2 行"));

        String written = tools.writeFile("nested/new.txt", "hello");
        assertTrue(written.contains("nested/new.txt"));
        assertEquals("hello", Files.readString(root.resolve("nested/new.txt")));

        assertThrows(IllegalArgumentException.class, () -> tools.readFile("lines.txt", 0, 1));
        assertThrows(IllegalArgumentException.class, () -> tools.readFile("lines.txt", 1, 401));
        assertThrows(IllegalArgumentException.class, () -> tools.readFile("missing.txt", null, null));
        assertThrows(SecurityException.class, () -> tools.writeFile("../escape.txt", "x"));
        assertThrows(SecurityException.class, () -> tools.readFile("../escape.txt", null, null));
    }
}
