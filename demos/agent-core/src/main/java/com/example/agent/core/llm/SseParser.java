package com.example.agent.core.llm;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * 最小 SSE 解析器：按空行分隔事件；data 多行用换行拼接；支持注释行与 event 字段。
 * 不依赖任何 HTTP 框架，读 Reader，逐事件回调；适合流式响应边读边处理。
 */
public final class SseParser {

    public record Event(String event, String data) {

        public Event {
            event = (event == null || event.isBlank()) ? "message" : event;
            data = data == null ? "" : data;
        }
    }

    private SseParser() {
    }

    public static void parse(Reader input, Consumer<Event> consumer) throws IOException {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(consumer, "consumer");
        BufferedReader reader = input instanceof BufferedReader
                ? (BufferedReader) input : new BufferedReader(input);

        String eventType = "message";
        List<String> dataLines = new ArrayList<>();
        String line;
        while ((line = reader.readLine()) != null) {
            if (line.isEmpty()) {
                dispatch(eventType, dataLines, consumer);
                eventType = "message";
                dataLines.clear();
                continue;
            }
            if (line.startsWith(":")) {
                continue;
            }
            int colon = line.indexOf(':');
            String field;
            String value;
            if (colon < 0) {
                field = line;
                value = "";
            } else {
                field = line.substring(0, colon);
                value = line.substring(colon + 1);
                if (value.startsWith(" ")) {
                    value = value.substring(1);
                }
            }
            if ("event".equals(field)) {
                eventType = value.isBlank() ? "message" : value;
            } else if ("data".equals(field)) {
                dataLines.add(value);
            }
        }
        dispatch(eventType, dataLines, consumer);
    }

    private static void dispatch(String eventType, List<String> dataLines,
                                 Consumer<Event> consumer) {
        if (dataLines.isEmpty()) {
            return;
        }
        consumer.accept(new Event(eventType, String.join("\n", dataLines)));
    }
}
