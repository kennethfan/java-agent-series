# A5 · 规划与反思

本模块对应系列第 5 篇，演示如何让 Agent 从“单轮 ReAct”升级为可预算、可反思的任务执行：

- **ExecutionBudget**：模型调用次数、工具调用次数、估算 token 三重预算
- **LoopDetector**：检测重复的工具调用（工具名 + 归一化参数）
- **GuardedAgent**：带预算与死循环检测的 ReAct 循环，超限时返回结构化停止原因
- **Plan / PlanStep / Planner / LlmPlanner**：让模型输出 JSON 步骤清单
- **PlanExecuteAgent**：先规划，再逐步执行（共享预算、按步骤做死循环检测），最后汇总草稿
- **Reflector / LlmReflector / ReflectiveAnswerer**：评审草稿 → 不通过则按问题修订（最多 `maxRevisions` 次）
- 示例目标：规划杭州三天行程，含景点、天气、2000 元内预算

## 运行

在仓库根目录执行：

```bash
export LLM_API_KEY=sk-xxx
# 可选：默认 https://api.deepseek.com / deepseek-chat
export LLM_BASE_URL=https://api.deepseek.com
export LLM_MODEL=deepseek-chat

mvn -q -DskipTests -pl a05-plan-reflect -am package exec:java
```

自定义目标：

```bash
mvn -q -DskipTests -pl a05-plan-reflect -am package exec:java \
  -Dexec.args="帮我规划一个杭州三天行程，总预算不超过2000元。"
```

输出包含：计划步骤、每步执行状态、汇总草稿、评审轮次/遗留问题、最终回答以及预算使用量。

## 离线测试

在仓库根目录执行：

```bash
mvn -q -o test
```

A5 相关测试：

- `ExecutionBudgetTest`：模型/工具/token 限额
- `LoopDetectorTest`：参数归一化后的重复调用检测
- `GuardedAgentTest`：带工具完成、重复调用中断、模型调用次数上限
- `LlmPlannerTest`：解析 Markdown 包裹的 JSON 计划、拒绝非法计划
- `LlmReflectorTest`：解析通过/未通过评审；评审输出损坏时 fail-closed
- `ReflectiveAnswererTest`：一次通过不修订、未通过后修订、达到修订上限仍失败
- `PlanReflectTest`：规划 → 两步工具执行 → 汇总 → 评审通过，核对预算用量

## 代码位置

| 文件 | 作用 |
|---|---|
| `agent-core/.../plan/ExecutionBudget.java` | 预算与超限异常 |
| `agent-core/.../plan/LoopDetector.java` | 重复工具调用检测 |
| `agent-core/.../plan/GuardedAgent.java` | 受保护的 ReAct 循环 |
| `agent-core/.../plan/PlanStep.java` / `Plan.java` | 计划结构 |
| `agent-core/.../plan/Planner.java` / `LlmPlanner.java` | 规划接口与模型实现 |
| `agent-core/.../plan/JsonReplies.java` | 解析模型 JSON 输出 |
| `agent-core/.../plan/Reflector.java` / `LlmReflector.java` | 评审接口与模型实现 |
| `agent-core/.../plan/ReflectiveAnswerer.java` | 评审-修订循环 |
| `agent-core/.../plan/PlanExecuteAgent.java` | 规划执行与汇总 |
| `a05-plan-reflect/.../TravelTools.java` | 只读旅行工具 |
| `a05-plan-reflect/.../Main.java` | 命令行入口 |

## 注意

- 规划器/评审器都依赖模型输出 JSON，代码中已兼容 ` ```json ` 代码块，但生产仍需处理模型输出异常、超时和重试；
- 评审与修订各自都是一次模型调用，示例预算 `maxModelCalls=20` 已为它们留出余量；
- 示例工具全部为只读、幂等、静态数据；真实写入工具仍需审批/权限控制（A2/A9）；
- `LoopDetector` 只做去空白后的词面匹配，不解析 JSON 键顺序；生产建议先做 JSON 规范化。
