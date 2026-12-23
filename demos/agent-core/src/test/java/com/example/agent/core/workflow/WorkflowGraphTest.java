package com.example.agent.core.workflow;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorkflowGraphTest {

    @Test
    void validatesStartNodesAndDuplicateEdges() {
        assertThrows(IllegalArgumentException.class,
                () -> WorkflowGraph.builder()
                        .node("a", state -> NodeResult.finish())
                        .build());
        assertThrows(IllegalArgumentException.class,
                () -> WorkflowGraph.builder().start("missing").build());
        assertThrows(IllegalArgumentException.class,
                () -> WorkflowGraph.builder()
                        .start("a")
                        .node("a", state -> NodeResult.finish())
                        .node("a", state -> NodeResult.finish())
                        .build());
        assertThrows(IllegalArgumentException.class,
                () -> WorkflowGraph.builder()
                        .start("a")
                        .node("a", state -> NodeResult.finish())
                        .edge("unknown", "a")
                        .build());
        WorkflowGraph.Builder builder = WorkflowGraph.builder()
                .start("a")
                .node("a", state -> NodeResult.finish())
                .edge("a", WorkflowGraph.END);
        assertThrows(IllegalArgumentException.class,
                () -> builder.edge("a", WorkflowGraph.END));
    }

    @Test
    void resolvesNextAndReportsMissingEdgeOrNode() {
        WorkflowGraph graph = WorkflowGraph.builder()
                .start("a")
                .node("a", state -> NodeResult.finish())
                .node("b", state -> NodeResult.finish())
                .edge("a", WorkflowGraph.END)
                .build();

        WorkflowState state = new WorkflowState();
        assertEquals(WorkflowGraph.END, graph.next("a", state));
        assertThrows(IllegalStateException.class, () -> graph.next("b", state));
        assertThrows(IllegalStateException.class, () -> graph.node("missing"));
    }
}
