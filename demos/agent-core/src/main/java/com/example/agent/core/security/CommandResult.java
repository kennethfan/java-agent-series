package com.example.agent.core.security;

/**
 * 受限命令执行结果：退出码、输出（可能截断）与是否截断。
 */
public record CommandResult(int exitCode, String output, boolean truncated) {

    public CommandResult {
        if (output == null) {
            throw new IllegalArgumentException("output 不能为 null");
        }
    }
}
