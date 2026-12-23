package com.example.agent.a11.langgraph4j;

import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphDefinition;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.action.AsyncNodeAction;
import org.bsc.langgraph4j.state.AgentState;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

/**
 * LangGraph4j 1.9.15 最小状态图示例：显式节点与边，不依赖任何 LLM，适合对照 A6 手写工作流。
 */
public final class RefundGraphSample {

    public static final class RefundState extends AgentState {

        public RefundState(Map<String, Object> initData) {
            super(initData);
        }
    }

    private RefundGraphSample() {
    }

    public static CompiledGraph<RefundState> build() throws GraphStateException {
        StateGraph<RefundState> graph = new StateGraph<>(RefundState::new)
                .addNode("classify", (AsyncNodeAction<RefundState>) state -> {
                    String input = String.valueOf(state.data().getOrDefault("input", ""));
                    String intent = input.contains("退款") ? "refund" : "other";
                    return CompletableFuture.completedFuture(Map.of("intent", intent));
                })
                .addNode("answer", (AsyncNodeAction<RefundState>) state -> {
                    String intent = String.valueOf(state.data().getOrDefault("intent", ""));
                    String reply = "refund".equals(intent)
                            ? "退款需人工审批" : "普通咨询已回复";
                    return CompletableFuture.completedFuture(Map.of("reply", reply));
                })
                .addEdge(GraphDefinition.START, "classify")
                .addEdge("classify", "answer")
                .addEdge("answer", GraphDefinition.END);
        return graph.compile();
    }

    public static String run(String input) throws GraphStateException {
        Optional<RefundState> result = build().invoke(Map.of("input", input));
        return result
                .map(state -> String.valueOf(state.data().get("reply")))
                .orElse("");
    }
}
