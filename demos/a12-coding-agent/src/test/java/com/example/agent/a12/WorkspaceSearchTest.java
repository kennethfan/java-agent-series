package com.example.agent.a12;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkspaceSearchTest {

    @TempDir
    Path temp;

    @Test
    void globsAndGrepsWhileSkippingIgnoredBinaryAndSymlinkFiles() throws Exception {
        Path root = Files.createDirectory(temp.resolve("repo"));
        write(root.resolve("src/main/A.java"), "class A { String needle = \"x\"; }\n");
        write(root.resolve("src/test/B.java"), "class B { String other = \"y\"; }\n");
        write(root.resolve("README.md"), "hello needle\n");
        write(root.resolve("target/Gen.java"), "class Gen { String needle = \"z\"; }\n");
        write(root.resolve(".git/config"), "needle\n");
        Files.createDirectories(root.resolve("bin"));
        Files.write(root.resolve("bin/blob.dat"), new byte[]{'n', 'e', 'e', 'd', 'l', 'e', 0, 1});
        Path outside = Files.writeString(temp.resolve("outside.txt"), "needle outside\n");
        Files.createSymbolicLink(root.resolve("linked.txt"), outside);

        WorkspaceSearch search = new WorkspaceSearch(new WorkspaceSandbox(root));

        assertEquals(List.of("src/main/A.java", "src/test/B.java"),
                search.glob("**/*.java", 50));
        assertEquals(List.of("README.md"), search.glob("*.md", 50));
        assertTrue(search.glob("missing/**/*.java", 50).isEmpty());

        List<String> hits = search.grep("needle", ".", 50);
        assertEquals(List.of("README.md:1: hello needle",
                "src/main/A.java:1: class A { String needle = \"x\"; }"), hits);
        assertEquals(List.of("README.md:1: hello needle"),
                search.grep("needle", "README.md", 50));
        assertEquals(1, search.grep("class", ".", 1).size());

        assertThrows(IllegalArgumentException.class, () -> search.grep("(", ".", 10));
        assertThrows(IllegalArgumentException.class, () -> search.grep("x", ".", 0));
        assertThrows(IllegalArgumentException.class, () -> search.glob("[", 10));
        assertThrows(IllegalArgumentException.class, () -> search.glob("*.java", 0));
        assertThrows(SecurityException.class, () -> search.grep("needle", "../outside.txt", 10));
    }

    private static void write(Path file, String content) throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }
}
