package com.example.agent.a08;

import com.example.agent.core.context.HeuristicTokenEstimator;
import com.example.agent.core.context.TokenEstimator;
import com.example.agent.core.eval.AgentRunOutput;
import com.example.agent.core.eval.EvalTarget;
import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import com.example.agent.core.obs.ObservedChatModel;
import com.example.agent.core.obs.ObservedTool;
import com.example.agent.core.obs.TraceRecorder;
import com.example.agent.core.plan.ExecutionBudget;
import com.example.agent.core.plan.GuardedAgent;
import com.example.agent.core.plan.LoopDetector;
import com.example.agent.core.tool.AnnotatedTool;
import com.example.agent.core.tool.AnnotatedToolFactory;
import com.example.agent.core.tool.ToolRegistry;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A8 被评测目标：使用 GuardedAgent + A2 工具系统，并对模型和工具插桩记录 GenAI 风格 Span。
 * 每次 run 创建独立 TraceRecorder，避免不同用例的 Span 混在一起。
 */
public final class SupportEvalTarget implements EvalTarget {

    private static final String SYSTEM_PROMPT =
            "你是售后客服助手。回答订单或退款问题前，必须先调用 lookup_order 或 refund_policy 获取资料；"
                    + "只依据工具结果回答，不要编造政策。回答简洁，使用中文。";

    private final ChatModel rawModel;
    private final String provider;
    private final String modelName;
    private final TokenEstimator estimator;
    private final ObjectMapper mapper = new ObjectMapper();

    public SupportEvalTarget(ChatModel rawModel, String provider, String modelName,
                             TokenEstimator estimator) {
        this.rawModel = Objects.requireNonNull(rawModel, "rawModel");
        if (provider == null || provider.isBlank()) {
            throw new IllegalArgumentException("provider 不能为空");
        }
        if (modelName == null || modelName.isBlank()) {
            throw new IllegalArgumentException("modelName 不能为空");
        }
        this.provider = provider;
        this.modelName = modelName;
        this.estimator = Objects.requireNonNull(estimator, "estimator");
    }

    @Override
    public AgentRunOutput run(String input) {
        TraceRecorder recorder = new TraceRecorder();
        ChatModel observedModel = new ObservedChatModel(
                rawModel, recorder, estimator, provider, modelName);
        ToolRegistry registry = new ToolRegistry(mapper);
        for (AnnotatedTool tool : AnnotatedToolFactory.from(new SupportTools(), mapper)) {
            registry.register(new ObservedTool(tool, recorder));
        }
        GuardedAgent agent = new GuardedAgent(observedModel, registry, SYSTEM_PROMPT,
                new ExecutionBudget(8, 8, 8000, new HeuristicTokenEstimator()),
                new LoopDetector(3));
        GuardedAgent.RunResult result = agent.run(input);
        if (!result.succeeded()) {
            throw new IllegalStateException("Agent 未完成: " + result.stopReason());
        }
        List<String> tools = new ArrayList<>();
        for (Message message : result.transcript()) {
            List<ToolCall> calls = message.toolCalls();
            if (calls == null) {
                continue;
            }
            for (ToolCall call : calls) {
                tools.add(call.function().name());
            }
        }
        return new AgentRunOutput(result.answer() == null ? "" : result.answer(),
                tools, recorder.spans());
    }
}
