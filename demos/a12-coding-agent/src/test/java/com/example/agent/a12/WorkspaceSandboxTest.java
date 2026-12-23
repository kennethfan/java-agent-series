package com.example.agent.a12;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkspaceSandboxTest {

    @TempDir
    Path temp;

    @Test
    void resolvesInsidePathsAndCreatesWriteParents() throws Exception {
        Path root = Files.createDirectory(temp.resolve("repo"));
        Files.writeString(root.resolve("hello.txt"), "hello", StandardCharsets.UTF_8);
        Files.createDirectories(root.resolve(".git"));
        Files.writeString(root.resolve(".git/config"), "secret", StandardCharsets.UTF_8);
        WorkspaceSandbox sandbox = new WorkspaceSandbox(root);

        Path read = sandbox.resolveRead("hello.txt");
        assertEquals(root.toRealPath().resolve("hello.txt"), read);
        assertEquals("hello", Files.readString(read));
        assertEquals("hello.txt", sandbox.relative(read));

        Path write = sandbox.resolveWrite("sub/dir/new.txt");
        Files.writeString(write, "new", StandardCharsets.UTF_8);
        assertEquals("new", Files.readString(root.resolve("sub/dir/new.txt")));
        assertTrue(Files.isDirectory(root.resolve("sub/dir")));

        assertEquals(root.toRealPath(), sandbox.resolveExisting("."));
        assertThrows(IllegalArgumentException.class, () -> sandbox.resolveRead("."));
        assertThrows(IllegalArgumentException.class, () -> sandbox.resolveRead("missing.txt"));
        assertThrows(IllegalArgumentException.class, () -> sandbox.resolveRead(" "));
        assertThrows(SecurityException.class, () -> sandbox.resolveRead(".git/config"));
        assertThrows(SecurityException.class, () -> sandbox.resolveWrite(".git/config"));
        assertThrows(SecurityException.class, () -> sandbox.resolveWrite("."));
    }

    @Test
    void rejectsTraversalAbsolutePathsAndSymlinkEscapes() throws Exception {
        Path root = Files.createDirectory(temp.resolve("repo"));
        Path outsideFile = Files.writeString(temp.resolve("outside.txt"), "outside", StandardCharsets.UTF_8);
        Path outsideDir = Files.createDirectory(temp.resolve("outside-dir"));
        WorkspaceSandbox sandbox = new WorkspaceSandbox(root);

        assertThrows(SecurityException.class, () -> sandbox.resolveRead("../outside.txt"));
        assertThrows(SecurityException.class, () -> sandbox.resolveRead(outsideFile.toString()));
        assertThrows(SecurityException.class, () -> sandbox.resolveWrite("../escaped.txt"));
        assertThrows(SecurityException.class, () -> sandbox.resolveWrite(outsideFile.toString()));

        Files.createSymbolicLink(root.resolve("link.txt"), outsideFile);
        Files.createSymbolicLink(root.resolve("linked-dir"), outsideDir);
        Files.writeString(root.resolve("real.txt"), "real", StandardCharsets.UTF_8);
        assertThrows(SecurityException.class, () -> sandbox.resolveRead("link.txt"));
        assertThrows(SecurityException.class, () -> sandbox.resolveWrite("linked-dir/new.txt"));
        assertThrows(SecurityException.class, () -> sandbox.resolveWrite("link.txt"));
        assertThrows(SecurityException.class, () -> sandbox.resolveExisting("linked-dir"));
        assertThrows(IllegalArgumentException.class, () -> sandbox.relative(outsideFile));
    }
}
