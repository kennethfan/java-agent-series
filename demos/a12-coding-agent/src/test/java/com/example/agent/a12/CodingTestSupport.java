package com.example.agent.a12;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

final class CodingTestSupport {

    private CodingTestSupport() {
    }

    static ChatResponse toolCall(String id, String name, String argumentsJson) {
        ToolCall call = new ToolCall(id, "function", new ToolCall.Function(name, argumentsJson));
        return new ChatResponse("resp-" + id,
                List.of(new ChatResponse.Choice(0,
                        Message.assistant(null, List.of(call)), "tool_calls")), null);
    }

    static ChatResponse answer(String content) {
        return new ChatResponse("resp-final",
                List.of(new ChatResponse.Choice(0,
                        Message.assistant(content, null), "stop")), null);
    }

    static ChatModel script(ChatResponse... responses) {
        Deque<ChatResponse> queue = new ArrayDeque<>(List.of(responses));
        return (messages, tools) -> {
            if (queue.isEmpty()) {
                throw new IllegalStateException("脚本模型响应已用尽");
            }
            return queue.removeFirst();
        };
    }

    static GitRepository initSampleRepo(Path root) throws Exception {
        DemoWorkspace.seed(root);
        WorkspaceSandbox sandbox = new WorkspaceSandbox(root);
        GitRepository repository = new GitRepository(sandbox, GitRepository.detectGitExecutable(),
                Duration.ofSeconds(15), 16_000);
        repository.init();
        repository.commitAll("baseline: demo billing service");
        return repository;
    }
}
