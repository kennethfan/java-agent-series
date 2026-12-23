package com.example.agent.core.multi;

/**
 * 一个可被 Supervisor 委派/交接的 Agent。
 * 它只收到发给自己的 AgentMessage，不直接访问其他 Agent 的私有上下文。
 */
public interface WorkerAgent {

    AgentCard card();

    WorkerResult handle(AgentMessage message);
}
