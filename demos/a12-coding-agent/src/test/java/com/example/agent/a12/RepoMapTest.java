package com.example.agent.a12;

import com.example.agent.core.context.HeuristicTokenEstimator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RepoMapTest {

    @TempDir
    Path temp;

    @Test
    void listsFilesSortedExcludesIgnoredDirsAndRespectsTokenBudget() throws Exception {
        Path root = Files.createDirectory(temp.resolve("repo"));
        Files.createDirectories(root.resolve("src/main"));
        Files.createDirectories(root.resolve("target"));
        Files.createDirectories(root.resolve(".git"));
        Files.createDirectories(root.resolve("node_modules/pkg"));
        Files.writeString(root.resolve("README.md"), "hello");
        Files.writeString(root.resolve("src/main/A.java"), "class A {}");
        Files.writeString(root.resolve("target/Gen.java"), "class Gen {}");
        Files.writeString(root.resolve(".git/config"), "secret");
        Files.writeString(root.resolve("node_modules/pkg/index.js"), "x");
        for (int i = 0; i < 30; i++) {
            Files.writeString(root.resolve("src/main/FileWithLongName" + i + ".java"), "class C {}");
        }
        WorkspaceSandbox sandbox = new WorkspaceSandbox(root);
        HeuristicTokenEstimator estimator = new HeuristicTokenEstimator();

        String full = RepoMap.render(sandbox, estimator, 2000);
        assertTrue(full.contains("README.md"));
        assertTrue(full.contains("src/main/A.java"));
        assertTrue(full.contains("src/main/FileWithLongName29.java"));
        assertFalse(full.contains("target/Gen.java"));
        assertFalse(full.contains(".git/config"));
        assertFalse(full.contains("node_modules"));
        assertTrue(estimator.estimate(full) <= 2000);

        String small = RepoMap.render(sandbox, estimator, 120);
        assertTrue(estimator.estimate(small) <= 120, () -> "tokens=" + estimator.estimate(small));
        assertTrue(small.contains("其余"));
        assertTrue(small.length() < full.length());

        List<String> files = RepoMap.listFiles(sandbox, 5);
        assertEquals(5, files.size());
        assertEquals(List.of("README.md"), RepoMap.listFiles(sandbox, 1));
        assertThrows(IllegalArgumentException.class, () -> RepoMap.render(sandbox, estimator, 32));
        assertThrows(IllegalArgumentException.class, () -> RepoMap.listFiles(sandbox, 0));
    }
}
