# A8 · 评测与可观测性：Agent 怎么算“好”

本模块对应系列第 8 篇，演示最小可用的评测框架与 GenAI 风格可观测性：

- **观测插桩（agent-core/obs）**
  - `TraceRecorder` / `TraceSpan`：教学用内存 Tracer，Span 带名称、类型、耗时、属性、状态与错误类型
  - `GenAiSemconv`：对齐 OpenTelemetry GenAI 语义约定的属性键常量
  - `ObservedChatModel` / `ObservedTool`：装饰器记录模型与工具调用的 Span、token（usage 缺失时用 A3 估算并标记 estimated）
  - `TraceMetrics`：从 Span 汇总模型/工具调用次数、错误、token、耗时和可配置单价的成本估算
- **评测（agent-core/eval）**
  - `EvalCase` / `AgentRunOutput` / `EvalTarget`：评测输入、输出与可选 Span
  - `RuleEvaluator`：工具轨迹、必需/禁用关键词的确定性检查
  - `LlmAnswerJudge`：LLM-as-judge，解析严格 JSON；坏输出/越界/调用失败 fail-closed
  - `EvalHarness` / `EvalReport` / `EvalResult`：逐用例执行、失败不中断整批、汇总通过率/平均延迟/失败用例
- **示例（a08）**
  - `SupportTools`：`lookup_order`、`refund_policy` 两个只读工具
  - `EvalCases`：3 个评测用例（政策查询、已发货退款、小额未发货退款）
  - `SupportEvalTarget`：用 `GuardedAgent`（A5）+ 注解工具（A2）+ `Observed*` 装饰器执行每个用例
  - `Main`：运行评测并打印规则/裁判/指标/Span，支持 `EVAL_MIN_PASS_RATE` 阈值门禁

## 运行

在仓库根目录执行：

```bash
export LLM_API_KEY=sk-xxx
# 可选：默认 https://api.deepseek.com / deepseek-chat
export LLM_BASE_URL=https://api.deepseek.com
export LLM_MODEL=deepseek-chat

# 可选：成本估算单价（USD / 百万 token；按你的服务商账单填写）
export LLM_INPUT_USD_PER_MILLION=0.27
export LLM_OUTPUT_USD_PER_MILLION=1.10

# 可选：CI 通过率阈值，默认 0.67；低于阈值退出码 1
export EVAL_MIN_PASS_RATE=0.67

mvn -q -DskipTests -pl a08-evals-observability -am package exec:java
```

自定义单题评测（只走裁判）：

```bash
mvn -q -DskipTests -pl a08-evals-observability -am package exec:java \
  -Dexec.args="订单 ORD-1001 已发货且有凭证，能退款吗？"
```

> 示例用真实模型执行评测；模型是否遵循“先调工具再回答”会影响工具轨迹和规则通过率，这正是评测要暴露的问题。离线测试全部使用脚本化模型，不访问网络。

## 离线测试

在仓库根目录执行：

```bash
mvn -q -o test
```

A8 相关测试：

- `ObservedTelemetryTest`：Span 属性/usage/成本估算、usage 缺失估算、模型与工具错误 Span
- `RuleEvaluatorTest`：轨迹精确匹配、关键词与禁用词、无规则 case
- `LlmAnswerJudgeTest`：JSON 解析与上下文、非法/越界/模型异常 fail-closed
- `EvalHarnessTest`：规则 + 裁判汇总报告、目标异常不中断整批、无裁判模式
- `SupportEvalTest`：脚本化模型驱动工具轨迹 → Span 指标 → 规则评测通过
- `EvalSuiteTest`：JUnit 5 `@TestFactory` 按评测用例动态生成测试 + 通过率校验

## 代码位置

| 文件 | 作用 |
|---|---|
| `agent-core/.../obs/GenAiSemconv.java` | GenAI 语义约定属性键 |
| `agent-core/.../obs/TraceSpan.java` / `TraceRecorder.java` | Span、Tracer |
| `agent-core/.../obs/TraceMetrics.java` | 指标汇总与成本估算 |
| `agent-core/.../obs/ObservedChatModel.java` / `ObservedTool.java` | 模型/工具插桩装饰器 |
| `agent-core/.../eval/EvalCase.java` / `AgentRunOutput.java` / `EvalTarget.java` | 评测输入输出协议 |
| `agent-core/.../eval/RuleEvaluator.java` / `RuleCheckResult.java` | 规则检查 |
| `agent-core/.../eval/LlmAnswerJudge.java` / `AnswerJudge.java` / `JudgeVerdict.java` | 语义裁判 |
| `agent-core/.../eval/EvalHarness.java` / `EvalReport.java` / `EvalResult.java` | 评测运行与报告 |
| `a08-evals-observability/.../SupportTools.java` / `EvalCases.java` / `SupportEvalTarget.java` / `Main.java` | 演示目标、用例与入口 |

## 注意

- `TraceRecorder` 是教学用内存实现；生产应导出到 OpenTelemetry SDK / OTLP（属性键用 `GenAiSemconv` 对齐，但注意语义约定版本变化，比如 `gen_ai.provider.name` / `gen_ai.system`）。
- `LlmAnswerJudge` 与目标模型共用同一模型只是演示；生产建议使用独立裁判模型、固定 rubric、人工标注校准与抽检。
- 成本单价必须配置，不要把某供应商的临时价格写死；`TraceMetrics.Summary.estimatedCostUsd` 只是估算。
- 规则检查与 LLM 裁判只能降低风险，不能证明正确性；关键业务规则（金额、退款）仍应落到确定性工具/工作流与人工审批。
- `ObservedChatModel` 在响应无 usage 时用 `TokenEstimator` 估算并标记 `gen_ai.usage.estimated=true`，不要把估算当账单。
