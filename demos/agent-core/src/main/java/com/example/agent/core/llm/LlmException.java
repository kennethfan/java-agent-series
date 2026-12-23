package com.example.agent.core.llm;

/**
 * 模型调用失败（网络异常、非 2xx、响应无法解析）。
 */
public class LlmException extends RuntimeException {

    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}
