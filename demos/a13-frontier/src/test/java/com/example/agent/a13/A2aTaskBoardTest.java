package com.example.agent.a13;

import com.example.agent.a13.A2aTaskBoard.Artifact;
import com.example.agent.a13.A2aTaskBoard.Message;
import com.example.agent.a13.A2aTaskBoard.State;
import com.example.agent.a13.A2aTaskBoard.TaskSnapshot;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class A2aTaskBoardTest {

    @Test
    void supportsInputRequiredRoundTripCompletionAndQueries() throws Exception {
        A2aTaskBoard board = new A2aTaskBoard();
        TaskSnapshot created = board.sendMessage("ctx-1", null, new Message("user", "退款 ORD-1001"));
        assertEquals("task-1", created.taskId());
        assertEquals(State.WORKING, created.state());
        assertEquals(1, created.messages().size());

        TaskSnapshot waiting = board.requireInput(created.taskId(), "请提供订单号");
        assertEquals(State.INPUT_REQUIRED, waiting.state());
        assertEquals(2, waiting.messages().size());
        assertEquals("agent", waiting.messages().get(1).role());

        TaskSnapshot resumed = board.sendMessage("ctx-1", created.taskId(),
                new Message("user", "ORD-1001"));
        assertEquals(State.WORKING, resumed.state());
        assertEquals(3, resumed.messages().size());

        TaskSnapshot completed = board.complete(created.taskId(),
                new Artifact("a1", "draft", "text/plain", "退款草案"),
                "草案已生成，待审批");
        assertEquals(State.COMPLETED, completed.state());
        assertEquals(1, completed.artifacts().size());
        assertEquals(4, completed.messages().size());
        assertEquals(completed, board.getTask("task-1").orElseThrow());
        assertEquals(1, board.listTasks().size());

        A2aTaskBoard.AgentCardDocument card = board.agentCard("https://example.invalid/card.json");
        JsonNode json = new ObjectMapper().valueToTree(card);
        assertEquals("A13 示例客服 Agent", json.path("name").asText());
        assertEquals(2, json.path("skills").size());
        assertTrue(json.has("version"));
    }

    @Test
    void rejectsInvalidTransitionsAndTerminalTaskOperations() {
        A2aTaskBoard board = new A2aTaskBoard();
        TaskSnapshot task = board.sendMessage("ctx-1", null, new Message("user", "查询订单"));
        assertThrows(IllegalArgumentException.class, () -> board.sendMessage("ctx-other", task.taskId(),
                new Message("user", "错误上下文")));
        assertThrows(IllegalArgumentException.class, () -> board.sendMessage("ctx-1", task.taskId(),
                new Message("agent", "角色不对")));
        assertThrows(IllegalStateException.class, () -> board.sendMessage("ctx-1", task.taskId(),
                new Message("user", "WORKING 时不接受普通消息")));

        TaskSnapshot failed = board.fail(task.taskId(), "上游超时");
        assertEquals(State.FAILED, failed.state());
        assertEquals("上游超时", failed.error());
        assertThrows(IllegalStateException.class, () -> board.cancel(task.taskId()));
        assertThrows(IllegalStateException.class, () -> board.complete(task.taskId(),
                new Artifact("a", "n", "text/plain", "x"), null));
        assertThrows(IllegalStateException.class, () -> board.requireInput(task.taskId(), "还能继续吗"));

        TaskSnapshot second = board.sendMessage("ctx-2", null, new Message("user", "取消我"));
        TaskSnapshot canceled = board.cancel(second.taskId());
        assertEquals(State.CANCELED, canceled.state());
        assertThrows(IllegalStateException.class, () -> board.sendMessage("ctx-2", second.taskId(),
                new Message("user", "取消后还能发消息吗")));
        assertTrue(board.getTask("unknown").isEmpty());
        assertTrue(board.getTask("").isEmpty());
    }
}
