package com.example.agent.core.reliability;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.ModelCallException;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolDefinition;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 模型路由器：根据消息/工具选择路由名，再委托对应模型。
 * 路由规则应由离线评测验证（A8），未知路由快速失败；不要仅用长度就当作生产策略。
 */
public final class ModelRouter implements ChatModel {

    @FunctionalInterface
    public interface RouteSelector {
        String select(List<Message> messages, List<ToolDefinition> tools);
    }

    private final Map<String, ChatModel> routes;
    private final RouteSelector selector;

    public ModelRouter(Map<String, ChatModel> routes, RouteSelector selector) {
        Objects.requireNonNull(routes, "routes");
        if (routes.isEmpty()) {
            throw new IllegalArgumentException("routes 不能为空");
        }
        Map<String, ChatModel> copy = new LinkedHashMap<>();
        for (Map.Entry<String, ChatModel> entry : routes.entrySet()) {
            requireRouteName(entry.getKey(), "route");
            copy.put(entry.getKey(), Objects.requireNonNull(entry.getValue(), "route model"));
        }
        this.routes = Collections.unmodifiableMap(copy);
        this.selector = Objects.requireNonNull(selector, "selector");
    }

    @Override
    public ChatResponse chat(List<Message> messages, List<ToolDefinition> tools) {
        List<Message> safeMessages = messages == null ? List.of() : messages;
        List<ToolDefinition> safeTools = tools == null ? List.of() : tools;
        String route = selector.select(safeMessages, safeTools);
        ChatModel model = route == null ? null : routes.get(route);
        if (model == null) {
            throw new ModelCallException(ModelCallException.Kind.CLIENT_ERROR,
                    "未知模型路由: " + route);
        }
        return model.chat(safeMessages, safeTools);
    }

    public Set<String> routeNames() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(routes.keySet()));
    }

    /** 示例路由：按最后一条用户消息的字符数路由（仅演示用，生产应以评测与任务分类为依据）。 */
    public static RouteSelector byUserInputLength(int thresholdChars,
                                                 String shortRoute, String longRoute) {
        if (thresholdChars < 0) {
            throw new IllegalArgumentException("thresholdChars 不能为负");
        }
        requireRouteName(shortRoute, "shortRoute");
        requireRouteName(longRoute, "longRoute");
        return (messages, tools) -> {
            String lastUserText = "";
            for (int i = messages.size() - 1; i >= 0; i--) {
                Message message = messages.get(i);
                if (message != null && "user".equals(message.role())
                        && message.content() != null) {
                    lastUserText = message.content();
                    break;
                }
            }
            return lastUserText.length() > thresholdChars ? longRoute : shortRoute;
        };
    }

    private static void requireRouteName(String name, String field) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
