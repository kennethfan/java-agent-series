package com.example.agent.core.security;

/**
 * 命令启动、等待、超时或读取输出失败时抛出。
 */
public class CommandExecutionException extends RuntimeException {

    public CommandExecutionException(String message) {
        super(message);
    }

    public CommandExecutionException(String message, Throwable cause) {
        super(message, cause);
    }
}
