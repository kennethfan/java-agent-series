package com.example.agent.core.security;

import com.example.agent.core.tool.Tool;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Objects;

/**
 * 工具输出脱敏装饰器：工具结果交给模型/调用方前统一移除常见敏感信息。
 */
public final class MaskingTool implements Tool {

    private final Tool delegate;
    private final SensitiveDataMasker masker;

    public MaskingTool(Tool delegate, SensitiveDataMasker masker) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.masker = Objects.requireNonNull(masker, "masker");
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
        String result = delegate.execute(arguments);
        return result == null ? null : masker.mask(result);
    }
}
