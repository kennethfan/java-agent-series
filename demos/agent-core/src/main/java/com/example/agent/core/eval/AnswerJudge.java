package com.example.agent.core.eval;

/**
 * 语义评测裁判。实现可以是 LLM-as-judge，也可以是专家标注或确定性模拟。
 */
public interface AnswerJudge {

    JudgeVerdict judge(EvalCase evalCase, AgentRunOutput output);
}
