package com.example.agent.a13;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * AG-UI 形状的事件流：把一次 Agent Run 的文本增量、工具调用等表示为可回放事件，
 * 并编码为 SSE（data: JSON）。演示稳定核心事件名与“事件 -> UI 状态”的正交关系；
 * 不实现 AG-UI SDK、前端或完整事件集合（事件目录见官方文档，见 README）。
 */
public final class AgUiEvents {

    private static final String TEXT_MESSAGE_ID = "msg-1";
    private static final String DEFAULT_THREAD_ID = "thread-1";

    public record Event(String type, Map<String, Object> data) {

        public Event {
            if (type == null || type.isBlank()) {
                throw new IllegalArgumentException("event type 不能为空");
            }
            Objects.requireNonNull(data, "data");
            Map<String, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : data.entrySet()) {
                if (entry.getKey() == null || entry.getKey().isBlank()) {
                    throw new IllegalArgumentException("event data key 不能为空");
                }
                if ("type".equals(entry.getKey())) {
                    throw new IllegalArgumentException("event data 不能覆盖 type 字段");
                }
                if (entry.getValue() == null) {
                    throw new IllegalArgumentException("event data 值不能为 null: " + entry.getKey());
                }
                copy.put(entry.getKey(), entry.getValue());
            }
            data = java.util.Collections.unmodifiableMap(copy);
        }
    }

    public record ToolCallView(String toolCallId, String toolCallName, String arguments) {
    }

    public record RunView(String runId, String threadId, String text,
                          List<ToolCallView> toolCalls, boolean finished, String error) {

        public RunView {
            Objects.requireNonNull(text, "text");
            toolCalls = List.copyOf(Objects.requireNonNull(toolCalls, "toolCalls"));
            error = error == null ? "" : error;
        }
    }

    private AgUiEvents() {
    }

    /** 生成一段固定的演示 Run：文本分片 → 一个工具调用 → 结束。 */
    public static List<Event> sampleRun(String runId, String threadId, List<String> textChunks,
                                        String toolCallId, String toolCallName, String argumentsJson) {
        requireText(runId, "runId");
        String thread = (threadId == null || threadId.isBlank()) ? DEFAULT_THREAD_ID : threadId;
        Objects.requireNonNull(textChunks, "textChunks");
        if (textChunks.isEmpty()) {
            throw new IllegalArgumentException("textChunks 不能为空");
        }
        requireText(toolCallId, "toolCallId");
        requireText(toolCallName, "toolCallName");
        if (argumentsJson == null) {
            throw new IllegalArgumentException("argumentsJson 不能为 null");
        }

        List<Event> events = new ArrayList<>();
        events.add(event("RUN_STARTED", map("runId", runId, "threadId", thread)));
        events.add(event("TEXT_MESSAGE_START",
                map("messageId", TEXT_MESSAGE_ID, "role", "assistant")));
        for (String chunk : textChunks) {
            if (chunk == null || chunk.isEmpty()) {
                throw new IllegalArgumentException("文本分片不能为空字符串");
            }
            events.add(event("TEXT_MESSAGE_CONTENT",
                    map("messageId", TEXT_MESSAGE_ID, "delta", chunk)));
        }
        events.add(event("TEXT_MESSAGE_END", map("messageId", TEXT_MESSAGE_ID)));
        events.add(event("TOOL_CALL_START",
                map("toolCallId", toolCallId, "toolCallName", toolCallName)));
        events.add(event("TOOL_CALL_ARGS",
                map("toolCallId", toolCallId, "delta", argumentsJson)));
        events.add(event("TOOL_CALL_END", map("toolCallId", toolCallId)));
        events.add(event("RUN_FINISHED", map("runId", runId, "threadId", thread)));
        return List.copyOf(events);
    }

    /** 编码为 SSE 帧：每帧 `data: <JSON>\\n\\n`，JSON 顶层含 type 与事件字段。 */
    public static String toSse(List<Event> events, ObjectMapper mapper) {
        Objects.requireNonNull(events, "events");
        Objects.requireNonNull(mapper, "mapper");
        StringBuilder out = new StringBuilder();
        for (Event event : events) {
            Objects.requireNonNull(event, "event");
            ObjectNode root = mapper.createObjectNode();
            root.put("type", event.type());
            for (Map.Entry<String, Object> entry : event.data().entrySet()) {
                Object value = entry.getValue();
                if (value instanceof String s) {
                    root.put(entry.getKey(), s);
                } else {
                    root.set(entry.getKey(), mapper.valueToTree(value));
                }
            }
            try {
                out.append("data: ").append(mapper.writeValueAsString(root)).append("\n\n");
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("SSE 事件序列化失败", e);
            }
        }
        return out.toString();
    }

    /**
     * 把事件流回放为 UI 需要的聚合视图；校验明显的顺序错误（内容先于 start、重复 start 等）。
     */
    public static RunView replay(List<Event> events) {
        Objects.requireNonNull(events, "events");
        String runId = "";
        String threadId = "";
        boolean started = false;
        boolean finished = false;
        String error = "";
        Map<String, StringBuilder> messages = new LinkedHashMap<>();
        Set<String> openMessages = new LinkedHashSet<>();
        Set<String> closedMessages = new LinkedHashSet<>();
        Map<String, ToolBuilder> tools = new LinkedHashMap<>();
        Set<String> closedTools = new LinkedHashSet<>();

        for (Event event : events) {
            Objects.requireNonNull(event, "event");
            switch (event.type()) {
                case "RUN_STARTED" -> {
                    if (started) {
                        throw new IllegalStateException("RUN_STARTED 重复");
                    }
                    started = true;
                    runId = text(event, "runId");
                    threadId = text(event, "threadId");
                }
                case "TEXT_MESSAGE_START" -> {
                    String id = text(event, "messageId");
                    if (messages.containsKey(id) || closedMessages.contains(id)) {
                        throw new IllegalStateException("TEXT_MESSAGE_START 重复: " + id);
                    }
                    text(event, "role");
                    messages.put(id, new StringBuilder());
                    openMessages.add(id);
                }
                case "TEXT_MESSAGE_CONTENT" -> {
                    String id = text(event, "messageId");
                    if (!openMessages.contains(id)) {
                        throw new IllegalStateException("消息未开始或已结束: " + id);
                    }
                    messages.get(id).append(text(event, "delta"));
                }
                case "TEXT_MESSAGE_END" -> {
                    String id = text(event, "messageId");
                    if (!openMessages.remove(id)) {
                        throw new IllegalStateException("消息未处于打开状态: " + id);
                    }
                    closedMessages.add(id);
                }
                case "TOOL_CALL_START" -> {
                    String id = text(event, "toolCallId");
                    if (tools.containsKey(id)) {
                        throw new IllegalStateException("TOOL_CALL_START 重复: " + id);
                    }
                    tools.put(id, new ToolBuilder(text(event, "toolCallName")));
                }
                case "TOOL_CALL_ARGS" -> {
                    String id = text(event, "toolCallId");
                    ToolBuilder tool = tools.get(id);
                    if (tool == null || closedTools.contains(id)) {
                        throw new IllegalStateException("工具调用未开始或已结束: " + id);
                    }
                    tool.arguments.append(text(event, "delta"));
                }
                case "TOOL_CALL_END" -> {
                    String id = text(event, "toolCallId");
                    if (!tools.containsKey(id) || !closedTools.add(id)) {
                        throw new IllegalStateException("工具调用未开始或已结束: " + id);
                    }
                }
                case "RUN_FINISHED" -> finished = true;
                case "RUN_ERROR" -> error = text(event, "message");
                default -> {
                    // 协议可扩展；本例忽略未识别事件（如 STATE_* / STEP_* 等）。
                }
            }
        }

        StringBuilder text = new StringBuilder();
        for (StringBuilder builder : messages.values()) {
            text.append(builder);
        }
        List<ToolCallView> toolViews = new ArrayList<>();
        for (Map.Entry<String, ToolBuilder> entry : tools.entrySet()) {
            toolViews.add(new ToolCallView(entry.getKey(),
                    entry.getValue().name, entry.getValue().arguments.toString()));
        }
        return new RunView(runId, threadId, text.toString(), toolViews, finished, error);
    }

    private static final class ToolBuilder {
        private final String name;
        private final StringBuilder arguments = new StringBuilder();

        private ToolBuilder(String name) {
            this.name = name;
        }
    }

    private static Event event(String type, Map<String, Object> data) {
        return new Event(type, data);
    }

    private static Map<String, Object> map(String k1, Object v1, String k2, Object v2) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(k1, v1);
        data.put(k2, v2);
        return data;
    }

    private static Map<String, Object> map(String k1, Object v1) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(k1, v1);
        return data;
    }

    private static String text(Event event, String key) {
        Object value = event.data().get(key);
        if (!(value instanceof String s) || s.isBlank()) {
            throw new IllegalStateException(event.type() + " 缺少字符串字段 " + key);
        }
        return s;
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
