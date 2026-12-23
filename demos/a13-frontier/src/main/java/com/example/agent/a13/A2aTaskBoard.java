package com.example.agent.a13;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * A2A 形状的任务板：用一个可单测的状态机演示 SendMessage / GetTask / CancelTask 等操作
 * 背后的任务生命周期、上下文、input-required 往返与产物交付。
 *
 * <p>A2A v1.x 规范同时定义 JSON-RPC / REST / gRPC 等协议绑定；本类只实现内存中的操作语义，
 * 不实现网络绑定与 Agent Card 发现。字段/方法名不冒充规范 wire method 名。</p>
 */
public final class A2aTaskBoard {

    public enum State {
        SUBMITTED, WORKING, INPUT_REQUIRED, COMPLETED, FAILED, CANCELED;

        public boolean terminal() {
            return this == COMPLETED || this == FAILED || this == CANCELED;
        }
    }

    public record Message(String role, String text) {

        public Message {
            if (role == null || !(role.equals("user") || role.equals("agent"))) {
                throw new IllegalArgumentException("role 只能是 user 或 agent");
            }
            if (text == null || text.isBlank()) {
                throw new IllegalArgumentException("消息文本不能为空");
            }
        }
    }

    public record Artifact(String artifactId, String name, String mediaType, String text) {

        public Artifact {
            requireText(artifactId, "artifactId");
            requireText(name, "name");
            requireText(mediaType, "mediaType");
            if (text == null) {
                throw new IllegalArgumentException("artifact text 不能为 null");
            }
        }
    }

    public record TaskSnapshot(String taskId, String contextId, State state,
                               List<Message> messages, List<Artifact> artifacts, String error) {

        public TaskSnapshot {
            requireText(taskId, "taskId");
            requireText(contextId, "contextId");
            Objects.requireNonNull(state, "state");
            messages = List.copyOf(Objects.requireNonNull(messages, "messages"));
            artifacts = List.copyOf(Objects.requireNonNull(artifacts, "artifacts"));
            error = error == null ? "" : error;
        }
    }

    public record AgentCardDocument(String name, String description, String url,
                                    String version, List<String> skills) {

        public AgentCardDocument {
            requireText(name, "name");
            requireText(description, "description");
            requireText(url, "url");
            requireText(version, "version");
            skills = List.copyOf(Objects.requireNonNull(skills, "skills"));
            for (String skill : skills) {
                requireText(skill, "skill");
            }
        }
    }

    private static final class Task {
        private final String id;
        private final String contextId;
        private State state = State.WORKING;
        private final List<Message> messages = new ArrayList<>();
        private final List<Artifact> artifacts = new ArrayList<>();
        private String error = "";

        private Task(String id, String contextId, Message first) {
            this.id = id;
            this.contextId = contextId;
            this.messages.add(first);
        }

        private TaskSnapshot snapshot() {
            return new TaskSnapshot(id, contextId, state, messages, artifacts, error);
        }
    }

    private final Map<String, Task> tasks = new LinkedHashMap<>();
    private long nextTaskId = 1;

    /**
     * 发送消息：taskId 为空时创建新任务并进入 WORKING；
     * 任务处于 INPUT_REQUIRED 时，用户消息使其恢复 WORKING。
     */
    public TaskSnapshot sendMessage(String contextId, String taskId, Message message) {
        requireText(contextId, "contextId");
        Objects.requireNonNull(message, "message");
        if (!"user".equals(message.role())) {
            throw new IllegalArgumentException("sendMessage 只接受 role=user 的消息");
        }
        if (taskId == null || taskId.isBlank()) {
            String newId = "task-" + nextTaskId++;
            Task task = new Task(newId, contextId, message);
            tasks.put(newId, task);
            return task.snapshot();
        }
        Task task = requireTask(taskId);
        if (!task.contextId.equals(contextId)) {
            throw new IllegalArgumentException("contextId 与任务不匹配: " + contextId);
        }
        if (task.state == State.INPUT_REQUIRED) {
            task.messages.add(message);
            task.state = State.WORKING;
            return task.snapshot();
        }
        throw new IllegalStateException("任务状态 " + task.state + " 不接受普通消息: " + taskId);
    }

    /** WORKING -> INPUT_REQUIRED：Agent 需要用户补充信息。 */
    public TaskSnapshot requireInput(String taskId, String question) {
        Task task = requireTask(taskId);
        if (task.state != State.WORKING) {
            throw new IllegalStateException("只有 WORKING 任务可以要求补充输入，当前: " + task.state);
        }
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("问题不能为空");
        }
        task.messages.add(new Message("agent", question));
        task.state = State.INPUT_REQUIRED;
        return task.snapshot();
    }

    /** WORKING -> COMPLETED，并交付一个或多个产物。 */
    public TaskSnapshot complete(String taskId, Artifact artifact, String agentMessage) {
        Task task = requireTask(taskId);
        if (task.state != State.WORKING) {
            throw new IllegalStateException("只有 WORKING 任务可以完成，当前: " + task.state);
        }
        Objects.requireNonNull(artifact, "artifact");
        if (agentMessage != null && !agentMessage.isBlank()) {
            task.messages.add(new Message("agent", agentMessage));
        }
        task.artifacts.add(artifact);
        task.state = State.COMPLETED;
        return task.snapshot();
    }

    /** 非终态 -> FAILED，记录失败原因。 */
    public TaskSnapshot fail(String taskId, String reason) {
        Task task = requireTask(taskId);
        if (task.state.terminal()) {
            throw new IllegalStateException("任务已处于终态: " + task.state);
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("失败原因不能为空");
        }
        task.error = reason;
        task.state = State.FAILED;
        return task.snapshot();
    }

    /** 非终态 -> CANCELED；已完成/失败/已取消任务不可取消。 */
    public TaskSnapshot cancel(String taskId) {
        Task task = requireTask(taskId);
        if (task.state.terminal()) {
            throw new IllegalStateException("任务已处于终态: " + task.state);
        }
        task.state = State.CANCELED;
        return task.snapshot();
    }

    public Optional<TaskSnapshot> getTask(String taskId) {
        if (taskId == null || taskId.isBlank()) {
            return Optional.empty();
        }
        Task task = tasks.get(taskId);
        return task == null ? Optional.empty() : Optional.of(task.snapshot());
    }

    public List<TaskSnapshot> listTasks() {
        List<TaskSnapshot> snapshots = new ArrayList<>(tasks.size());
        for (Task task : tasks.values()) {
            snapshots.add(task.snapshot());
        }
        return List.copyOf(snapshots);
    }

    /** 示例 Agent Card；真实 A2A 通过约定 URL 发布，并包含能力、安全方案、扩展等字段。 */
    public AgentCardDocument agentCard(String url) {
        return new AgentCardDocument("A13 示例客服 Agent",
                "演示 A2A 任务状态机与 input-required 往返（离线示例）", url,
                "0.1.0", List.of("订单查询", "退款草案（交付前需人工审批）"));
    }

    private Task requireTask(String taskId) {
        if (taskId == null || taskId.isBlank()) {
            throw new IllegalArgumentException("taskId 不能为空");
        }
        Task task = tasks.get(taskId);
        if (task == null) {
            throw new IllegalArgumentException("未知任务: " + taskId);
        }
        return task;
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
