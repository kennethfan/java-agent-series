package com.example.agent.a12;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GitRepositoryTest {

    @TempDir
    Path temp;

    @Test
    void initializesCommitsAndReadsStatusDiffLog() throws Exception {
        Path root = Files.createDirectory(temp.resolve("repo"));
        DemoWorkspace.seed(root);
        WorkspaceSandbox sandbox = new WorkspaceSandbox(root);
        GitRepository repo = new GitRepository(sandbox, GitRepository.detectGitExecutable(),
                Duration.ofSeconds(15), 16_000);

        assertFalse(repo.isRepository());
        repo.init();
        assertTrue(repo.isRepository());
        repo.commitAll("baseline: demo billing service");
        assertTrue(repo.status().contains("工作区干净"));
        assertTrue(repo.log(5).contains("baseline: demo billing service"));

        String policy = root.resolve("src/main/java/demo/DiscountPolicy.java").toString();
        Files.writeString(Path.of(policy), Files.readString(Path.of(policy)).replace(">= 300", ">= 200"));
        String status = repo.status();
        assertTrue(status.contains("DiscountPolicy.java"), status);
        String diff = repo.diff();
        assertTrue(diff.contains(">= 200"), diff);
        assertTrue(diff.contains(">= 300"), diff);

        repo.commitAll("fix: vip discount threshold");
        assertTrue(repo.status().contains("工作区干净"));
        assertTrue(repo.log(5).contains("fix: vip discount threshold"));
        assertThrows(IllegalArgumentException.class, () -> repo.log(0));
        assertThrows(IllegalArgumentException.class, () -> repo.commitAll(" "));
    }
}
