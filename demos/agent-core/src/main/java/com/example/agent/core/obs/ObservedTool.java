package com.example.agent.core.obs;

import com.example.agent.core.tool.Tool;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Objects;

/**
 * Tool 装饰器：记录工具调用 Span；异常记录后继续抛出，交给上层（如 ToolRegistry）转成模型可见错误。
 */
public final class ObservedTool implements Tool {

    private final Tool delegate;
    private final TraceRecorder recorder;

    public ObservedTool(Tool delegate, TraceRecorder recorder) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.recorder = Objects.requireNonNull(recorder, "recorder");
    }

    @Override
    public String name() {
        return delegate.name();
    }

    @Override
    public String description() {
        return delegate.description();
    }

    @Override
    public JsonNode parameters() {
        return delegate.parameters();
    }

    @Override
    public String execute(JsonNode arguments) throws Exception {
        TraceRecorder.SpanHandle span = recorder.start(
                "execute_tool " + delegate.name(), TraceSpan.Kind.TOOL);
        span.attr(GenAiSemconv.OPERATION_NAME, "execute_tool")
                .attr(GenAiSemconv.TOOL_NAME, delegate.name());
        try {
            String result = delegate.execute(arguments);
            span.ok();
            return result;
        } catch (Exception e) {
            span.error(e.getClass().getSimpleName(), e.getMessage());
            throw e;
        } finally {
            span.close();
        }
    }
}
