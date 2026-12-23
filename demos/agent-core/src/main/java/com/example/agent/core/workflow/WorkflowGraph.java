package com.example.agent.core.workflow;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * 显式工作流图：节点 + 每条节点的出边路由函数。
 * 路由是确定性代码：静态 target 或根据 state 计算下一个节点；END 表示结束。
 */
public final class WorkflowGraph {

    public static final String END = "__END__";

    private final String startNode;
    private final Map<String, WorkflowNode> nodes;
    private final Map<String, Function<WorkflowState, String>> edges;

    private WorkflowGraph(Builder builder) {
        this.startNode = builder.start;
        this.nodes = Map.copyOf(builder.nodes);
        this.edges = Map.copyOf(builder.edges);
    }

    public String startNode() {
        return startNode;
    }

    public boolean hasNode(String name) {
        return nodes.containsKey(name);
    }

    public WorkflowNode node(String name) {
        WorkflowNode node = nodes.get(name);
        if (node == null) {
            throw new IllegalStateException("未知节点: " + name);
        }
        return node;
    }

    public String next(String from, WorkflowState state) {
        Function<WorkflowState, String> edge = edges.get(from);
        if (edge == null) {
            throw new IllegalStateException("节点缺少出边: " + from);
        }
        String next = edge.apply(state);
        if (next == null || next.isBlank()) {
            throw new IllegalStateException("节点路由返回空: " + from);
        }
        return next;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {

        private final Map<String, WorkflowNode> nodes = new LinkedHashMap<>();
        private final Map<String, Function<WorkflowState, String>> edges = new HashMap<>();
        private String start;

        public Builder start(String nodeName) {
            if (nodeName == null || nodeName.isBlank()) {
                throw new IllegalArgumentException("start 节点名不能为空");
            }
            this.start = nodeName;
            return this;
        }

        public Builder node(String name, WorkflowNode node) {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("节点名不能为空");
            }
            if (node == null) {
                throw new IllegalArgumentException("节点不能为空: " + name);
            }
            if (nodes.putIfAbsent(name, node) != null) {
                throw new IllegalArgumentException("节点重复: " + name);
            }
            return this;
        }

        public Builder edge(String from, String target) {
            if (target == null || target.isBlank()) {
                throw new IllegalArgumentException("目标节点不能为空");
            }
            return edge(from, state -> target);
        }

        public Builder edge(String from, Function<WorkflowState, String> router) {
            if (from == null || from.isBlank()) {
                throw new IllegalArgumentException("出边起始节点不能为空");
            }
            if (router == null) {
                throw new IllegalArgumentException("路由函数不能为空");
            }
            if (edges.putIfAbsent(from, router) != null) {
                throw new IllegalArgumentException("节点出边重复: " + from);
            }
            return this;
        }

        public WorkflowGraph build() {
            if (start == null) {
                throw new IllegalArgumentException("必须设置 start 节点");
            }
            if (!nodes.containsKey(start)) {
                throw new IllegalArgumentException("start 节点不存在: " + start);
            }
            for (String from : edges.keySet()) {
                if (!nodes.containsKey(from)) {
                    throw new IllegalArgumentException("出边起始节点不存在: " + from);
                }
            }
            return new WorkflowGraph(this);
        }
    }
}
