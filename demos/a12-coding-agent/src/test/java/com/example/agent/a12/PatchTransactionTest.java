package com.example.agent.a12;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PatchTransactionTest {

    @TempDir
    Path temp;

    @Test
    void appliesMultipleEditsAtomicallyAndRollsBack() throws Exception {
        Path root = Files.createDirectory(temp.resolve("repo"));
        Files.writeString(root.resolve("a.txt"), "alpha\nbeta\ngamma\n");
        WorkspaceSandbox sandbox = new WorkspaceSandbox(root);
        PatchTransaction tx = new PatchTransaction(sandbox);

        List<String> changed = tx.apply(List.of(
                new PatchTransaction.Edit("a.txt", "beta", "BETA"),
                new PatchTransaction.Edit("new/b.txt", "", "created")));

        assertEquals(List.of("a.txt", "new/b.txt"), changed);
        assertEquals("alpha\nBETA\ngamma\n", Files.readString(root.resolve("a.txt")));
        assertEquals("created", Files.readString(root.resolve("new/b.txt")));
        assertTrue(tx.isApplied());

        tx.rollback();
        tx.rollback();
        assertEquals("alpha\nbeta\ngamma\n", Files.readString(root.resolve("a.txt")));
        assertFalse(Files.exists(root.resolve("new/b.txt")));
        assertTrue(tx.isRolledBack());
    }

    @Test
    void rollsBackEarlierEditsWhenAnyEditFailsAndRejectsAmbiguity() throws Exception {
        Path root = Files.createDirectory(temp.resolve("repo"));
        Files.writeString(root.resolve("a.txt"), "alpha\nbeta\nalpha\n");
        WorkspaceSandbox sandbox = new WorkspaceSandbox(root);
        PatchTransaction tx = new PatchTransaction(sandbox);

        IllegalArgumentException ambiguous = assertThrows(IllegalArgumentException.class,
                () -> tx.apply(List.of(new PatchTransaction.Edit("a.txt", "alpha", "A"))));
        assertTrue(ambiguous.getMessage().contains("匹配多处"));
        assertEquals("alpha\nbeta\nalpha\n", Files.readString(root.resolve("a.txt")));

        PatchTransaction tx2 = new PatchTransaction(sandbox);
        assertThrows(IllegalArgumentException.class, () -> tx2.apply(List.of(
                new PatchTransaction.Edit("created.txt", "", "new"),
                new PatchTransaction.Edit("a.txt", "beta", "BETA"),
                new PatchTransaction.Edit("a.txt", "missing", "X"))));
        assertFalse(Files.exists(root.resolve("created.txt")));
        assertEquals("alpha\nbeta\nalpha\n", Files.readString(root.resolve("a.txt")));
        assertFalse(tx2.isApplied());

        PatchTransaction tx3 = new PatchTransaction(sandbox);
        assertThrows(IllegalArgumentException.class, () -> tx3.apply(List.of(
                new PatchTransaction.Edit("a.txt", "", "create-over-existing"))));
        assertEquals("alpha\nbeta\nalpha\n", Files.readString(root.resolve("a.txt")));
        assertThrows(IllegalStateException.class, tx3::rollback);
    }
}
