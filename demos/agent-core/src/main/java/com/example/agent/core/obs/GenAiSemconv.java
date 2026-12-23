package com.example.agent.core.obs;

/**
 * OpenTelemetry GenAI 语义约定的少量属性键（按约定版本对齐，升级时统一检查）。
 * 业务代码只引用常量，避免魔法字符串散落在各个插桩点。
 */
public final class GenAiSemconv {

    public static final String OPERATION_NAME = "gen_ai.operation.name";
    public static final String PROVIDER_NAME = "gen_ai.provider.name";
    public static final String REQUEST_MODEL = "gen_ai.request.model";
    public static final String USAGE_INPUT_TOKENS = "gen_ai.usage.input_tokens";
    public static final String USAGE_OUTPUT_TOKENS = "gen_ai.usage.output_tokens";
    public static final String TOOL_NAME = "gen_ai.tool.name";
    public static final String CONVERSATION_ID = "gen_ai.conversation.id";
    public static final String ERROR_TYPE = "error.type";
    public static final String ERROR_MESSAGE = "error.message";

    private GenAiSemconv() {
    }
}
