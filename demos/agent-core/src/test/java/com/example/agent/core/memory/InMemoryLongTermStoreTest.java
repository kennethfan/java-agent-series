package com.example.agent.core.memory;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryLongTermStoreTest {

    @Test
    void searchesByCosineSimilarityAndReturnsTopK() {
        InMemoryLongTermStore store = new InMemoryLongTermStore(new HashingEmbedder(256));
        store.remember(new MemoryRecord("pref_java", "用户常用 Java 工具链是 JDK 17 和 Maven 3.9。"));
        store.remember(new MemoryRecord("food", "用户喜欢在周末做川菜。"));

        List<InMemoryLongTermStore.ScoredMemory> results = store.search("我常用什么 Java 工具链？", 1);
        assertEquals(1, results.size());
        assertEquals("pref_java", results.get(0).record().id());
        assertTrue(results.get(0).score() > 0);
    }

    @Test
    void rememberWithSameIdReplacesAndForgetRemoves() {
        InMemoryLongTermStore store = new InMemoryLongTermStore(new HashingEmbedder(256));
        store.remember(new MemoryRecord("pref", "用户喜欢深色主题。"));
        store.remember(new MemoryRecord("pref", "用户喜欢浅色主题。"));
        assertEquals(1, store.size());
        List<InMemoryLongTermStore.ScoredMemory> results = store.search("用户喜欢什么主题？", 1);
        assertTrue(results.get(0).record().text().contains("浅色"));
        assertTrue(store.forget("pref"));
        assertEquals(0, store.size());
        assertFalse(store.forget("pref"));
        assertTrue(store.search("用户喜欢什么主题？", 1).isEmpty());
    }
}
