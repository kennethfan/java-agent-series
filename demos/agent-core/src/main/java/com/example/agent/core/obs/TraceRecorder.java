package com.example.agent.core.obs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 教学用内存 Tracer：创建 Span 并在 close 时落库。
 * 真实项目可把同样的属性和状态导出到 OpenTelemetry SDK / OTLP，不必自己实现后端。
 */
public final class TraceRecorder {

    private final List<TraceSpan> spans = Collections.synchronizedList(new ArrayList<>());

    public SpanHandle start(String name, TraceSpan.Kind kind) {
        return new SpanHandle(this, name, kind, System.nanoTime());
    }

    private void record(TraceSpan span) {
        spans.add(span);
    }

    public List<TraceSpan> spans() {
        synchronized (spans) {
            return List.copyOf(spans);
        }
    }

    public void clear() {
        spans.clear();
    }

    /** Span 句柄：设置属性/状态，在 finally 中 close，避免异常路径漏记。 */
    public static final class SpanHandle implements AutoCloseable {

        private final TraceRecorder recorder;
        private final String name;
        private final TraceSpan.Kind kind;
        private final long startNanos;
        private final Map<String, Object> attributes = new LinkedHashMap<>();
        private TraceSpan.Status status = TraceSpan.Status.OK;
        private String errorType;
        private boolean ended;

        private SpanHandle(TraceRecorder recorder, String name, TraceSpan.Kind kind,
                           long startNanos) {
            this.recorder = recorder;
            this.name = name;
            this.kind = kind;
            this.startNanos = startNanos;
        }

        public SpanHandle attr(String key, Object value) {
            if (key == null || key.isBlank()) {
                throw new IllegalArgumentException("属性名不能为空");
            }
            if (!(value instanceof String || value instanceof Number || value instanceof Boolean)) {
                throw new IllegalArgumentException("属性值必须是 String/Number/Boolean: " + key);
            }
            attributes.put(key, value);
            return this;
        }

        public SpanHandle ok() {
            this.status = TraceSpan.Status.OK;
            this.errorType = null;
            return this;
        }

        public SpanHandle error(String errorType, String message) {
            this.status = TraceSpan.Status.ERROR;
            this.errorType = (errorType == null || errorType.isBlank()) ? "Error" : errorType;
            if (message != null && !message.isBlank()) {
                attributes.put(GenAiSemconv.ERROR_MESSAGE, message);
            }
            return this;
        }

        @Override
        public void close() {
            if (ended) {
                return;
            }
            ended = true;
            recorder.record(new TraceSpan(name, kind, startNanos, System.nanoTime(),
                    attributes, status, errorType));
        }
    }
}
