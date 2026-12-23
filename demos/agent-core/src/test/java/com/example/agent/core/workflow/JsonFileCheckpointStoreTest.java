package com.example.agent.core.workflow;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonFileCheckpointStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void savesAndLoadsCheckpointAcrossInstancesWithSafeFilename() throws IOException {
        Path dir = tempDir.resolve("cp");
        JsonFileCheckpointStore store = new JsonFileCheckpointStore(dir);
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("orderId", "ORD-1");
        state.put("amount", 880);
        state.put("shipped", true);
        state.put("items", List.of("a", "b"));

        Checkpoint checkpoint = new Checkpoint("refund/../订单-1",
                WorkflowStatus.WAITING_INPUT, "humanApproval", state, "请审批", 3, null);
        store.save(checkpoint);

        JsonFileCheckpointStore another = new JsonFileCheckpointStore(dir);
        Checkpoint loaded = another.load("refund/../订单-1").orElseThrow();

        assertEquals(WorkflowStatus.WAITING_INPUT, loaded.status());
        assertEquals("humanApproval", loaded.node());
        assertEquals("ORD-1", loaded.state().get("orderId"));
        assertEquals(880, ((Number) loaded.state().get("amount")).intValue());
        assertEquals(Boolean.TRUE, loaded.state().get("shipped"));
        assertEquals(List.of("a", "b"), loaded.state().get("items"));
        assertEquals("请审批", loaded.prompt());
        assertEquals(3, loaded.steps());

        try (var files = Files.list(dir)) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void returnsEmptyForMissingAndThrowsOnCorruptFile() throws IOException {
        Path dir = tempDir.resolve("corrupt");
        Files.createDirectories(dir);
        JsonFileCheckpointStore store = new JsonFileCheckpointStore(dir);
        assertTrue(store.load("missing").isEmpty());

        String encoded = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("bad".getBytes(StandardCharsets.UTF_8));
        Files.writeString(dir.resolve(encoded + ".json"), "{not-json");
        assertThrows(IllegalStateException.class, () -> store.load("bad"));
    }
}
