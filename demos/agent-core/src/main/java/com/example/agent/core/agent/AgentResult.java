package com.example.agent.core.agent;

import com.example.agent.core.model.Message;

import java.util.List;

/**
 * 一次 Agent 运行的完整结果。
 *
 * @param answer         最终回答；达到步数上限时为 null
 * @param transcript     完整消息轨迹（system / user / assistant / tool ...）
 * @param steps          实际调用模型的轮数
 * @param stoppedByLimit 是否因为达到 maxSteps 而停止
 */
public record AgentResult(String answer, List<Message> transcript, int steps, boolean stoppedByLimit) {
}
