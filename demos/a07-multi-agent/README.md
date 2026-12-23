# A7 · 多 Agent 系统：分工、协作与代价

本模块对应系列第 7 篇（扩展篇），演示一个 Supervisor + Worker 的售后退款客服团队：

- `SupervisorAgent`：根据卡片选择角色、维护轨迹、控制调用预算、校验交接白名单
- `LlmSupervisorRouter`：用模型输出 JSON 决定“委派给谁 / 最终回答”
- `LlmRoleWorker`：三个角色各自拥有独立系统提示词，只读取发给自己的 `AgentMessage`
- `HandoffPolicy`：默认拒绝所有 Worker 交接到其他 Worker，只允许显式配置的边
- 角色：
  - `order` 订单核对员：提取订单事实，不做退款决定
  - `refund` 退款初审员：金额 > 200 或已发货且符合条件时，必须交接给 `refund_specialist`
  - `refund_specialist` 退款复核专员：最终结论，不再交接
- 失败、未知 Agent、未授权交接、循环交接、超过最大调用次数都会返回 `FAILED` 并保留轨迹

## 运行

在仓库根目录执行：

```bash
export LLM_API_KEY=sk-xxx
# 可选：默认 https://api.deepseek.com / deepseek-chat
export LLM_BASE_URL=https://api.deepseek.com
export LLM_MODEL=deepseek-chat

mvn -q -DskipTests -pl a07-multi-agent -am package exec:java
```

自定义目标：

```bash
mvn -q -DskipTests -pl a07-multi-agent -am package exec:java \
  -Dexec.args="客户订单 ORD-1002：金额 128 元，支付后 2 天，未发货，申请退款。"
```

输出包含任务 ID、状态、Worker 调用次数、交接次数、完整轨迹（DELEGATE / HANDOFF / WORKER_DONE / FINAL / ERROR）和最终回答。

> 示例中 Supervisor 与 Worker 都通过模型接口调用；每一步都是独立模型调用，因此成本会随角色与交接次数增长。未配置 Key 时会提示并退出，不发起真实调用。

## 离线测试

在仓库根目录执行：

```bash
mvn -q -o test
```

A7 相关测试：

- `SupervisorAgentTest`：顺序委派与最终回答、允许的交接、禁用交接、Worker 失败传播、循环交接、未知 Worker、最大调用次数
- `HandoffPolicyTest`：默认拒绝、显式白名单、非法交接边
- `LlmSupervisorRouterTest`：解析 Markdown 包裹 JSON、委派与最终决策、非法输出
- `LlmRoleWorkerTest`：done/handoff/failed 解析、禁止目标/坏 JSON/模型异常
- `SupportTeamTest`：Supervisor → order → refund → handoff → refund_specialist → final 全链路

## 代码位置

| 文件 | 作用 |
|---|---|
| `agent-core/.../multi/AgentCard.java` | 对外能力卡片 |
| `agent-core/.../multi/AgentMessage.java` | 审计/关联的消息信封 |
| `agent-core/.../multi/WorkerAgent.java` / `WorkerResult.java` | Worker 接口与明确结果 |
| `agent-core/.../multi/RoutingDecision.java` / `SupervisorRouter.java` | 主管决策与路由接口 |
| `agent-core/.../multi/TraceEvent.java` / `SupervisorResult.java` | 轨迹与运行结果 |
| `agent-core/.../multi/HandoffPolicy.java` | 交接白名单 |
| `agent-core/.../multi/SupervisorAgent.java` | 多 Agent 编排核心 |
| `agent-core/.../multi/JsonOutput.java` | 模型 JSON 输出提取 |
| `agent-core/.../multi/LlmSupervisorRouter.java` | 模型驱动 Supervisor |
| `agent-core/.../multi/LlmRoleWorker.java` | 模型驱动角色 Worker |
| `a07-multi-agent/.../SupportTeam.java` | 退款客服团队与角色提示词 |
| `a07-multi-agent/.../Main.java` | 命令行入口 |

## 设计提示

- 多 Agent 不是“多开几个模型就更聪明”：每多一次委派/交接就多一次模型调用、延迟和上下文传递成本；
- 能在 Supervisor 确定的分工，用显式路由或白名单；只有确实需要模型判断时才用 `LlmSupervisorRouter` / `LlmRoleWorker`；
- Worker 只看到发给自己的消息；不要把一个 Agent 的私有系统提示词或完整对话塞给另一个；
- 交接必须有白名单、循环检测和调用上限；失败要早暴露并保留轨迹，不能吞掉；
- 真实系统还需认证、租户隔离、速率限制、重试/幂等与审计；A2A（跨进程 Agent 协作）会在此协议之上补身份与发现层（A13 继续展开）。
