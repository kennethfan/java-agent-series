# A6 · 工作流 vs 自主 Agent

本模块对应系列第 6 篇，演示“确定性优先 + 必要处才用 AI/人工”的退款审批工作流：

```text
validate ──invalid──────────────────────────→ reject
   │valid
   ↓
ruleEvaluate ──超过 7 天 / 已发货无凭证──────→ reject
   ├──金额 <= 200 且未发货────────────────→ autoApprove（不调用模型/人工）
   └──其他──────────────────────────────→ aiReview → humanApproval
                                                    ├── approved → refund
                                                    └── rejected → reject
```

## 运行

在仓库根目录执行：

```bash
# 不需要 Key：运行两条确定性路径（自动通过、规则拒绝）
mvn -q -DskipTests -pl a06-workflow -am package exec:java

# 配置 Key：额外运行 AI 摘要 + 人工审批暂停 → 模拟批准 → 退款完成
export LLM_API_KEY=sk-xxx
mvn -q -DskipTests -pl a06-workflow -am package exec:java
```

默认使用 DeepSeek（`LLM_BASE_URL` 默认 `https://api.deepseek.com`，`LLM_MODEL` 默认 `deepseek-chat`）。

断点保存在执行 Maven 的当前目录下的 `target/workflow-checkpoints/`（在仓库根目录 `demos/` 按上面命令执行时为 `demos/target/workflow-checkpoints/`，JSON 文件）；示例中自动调用 `engine.resume(highRunId, Map.of("approved", true))` 模拟外部审批系统提交结果，生产中应由审批接口或页面触发 `resume`。

## 规则

| 情况 | 路径 | 是否调用模型 | 是否人工 |
|---|---|---|---|
| 参数不完整/非法 | validate → reject | 否 | 否 |
| 超过支付后 7 天，或已发货且无凭证 | ruleEvaluate → reject | 否 | 否 |
| 金额 ≤ 200 且未发货 | ruleEvaluate → autoApprove | 否 | 否 |
| 其他情况（含高金额或已发货有凭证） | ruleEvaluate → aiReview → humanApproval | 是 | 是 |

人工输入：`resume(runId, Map.of("approved", true|false))`，`state.approvalDecision` 写入 `APPROVED`/`REJECTED`。

## 离线测试

在仓库根目录执行：

```bash
mvn -q -o test
```

A6 相关测试：

- `WorkflowGraphTest`：图构建校验、出边/未知节点
- `WorkflowEngineTest`：条件路由与完成断点、人工暂停/恢复、从 RUNNING 断点续跑、最大步数、坏 runId/节点异常
- `JsonFileCheckpointStoreTest`：跨实例保存加载、runId 文件名编码、缺失/损坏文件
- `RefundWorkflowTest`：自动通过、校验拒绝、规则拒绝、高金额暂停并批准、人工拒绝、文件断点跨引擎恢复

## 代码位置

| 文件 | 作用 |
|---|---|
| `agent-core/.../workflow/WorkflowStatus.java` | 运行状态 |
| `agent-core/.../workflow/NodeResult.java` | 继续 / 暂停 / 完成 |
| `agent-core/.../workflow/WorkflowState.java` | JSON 友好状态与类型读取 |
| `agent-core/.../workflow/WorkflowNode.java` | 节点函数接口 |
| `agent-core/.../workflow/WorkflowGraph.java` | 图定义与条件路由 |
| `agent-core/.../workflow/Checkpoint.java` | 断点记录 |
| `agent-core/.../workflow/CheckpointStore.java` / `InMemoryCheckpointStore.java` | 断点存储接口与内存实现 |
| `agent-core/.../workflow/JsonFileCheckpointStore.java` | 本地 JSON 文件存储（Base64 安全文件名 + 原子写入） |
| `agent-core/.../workflow/HumanApprovalNode.java` | 人工审批节点 |
| `agent-core/.../workflow/WorkflowRun.java` | 单次运行结果 |
| `agent-core/.../workflow/WorkflowEngine.java` | 执行、暂停、恢复与最大步数 |
| `a06-workflow/.../RefundWorkflow.java` | 退款审批图与节点 |
| `a06-workflow/.../Main.java` | 命令行入口 |

## 安全与工程提示

- 示例的 `resume` 输入来自调用方，真实系统必须校验审批人身份、订单归属与权限；不要把“能调用 resume”等同于“有权审批”
- `state` 只放简单、可序列化、非敏感数据；不要把密钥、完整证件号写入断点
- 文件断点适合单机演示；多实例部署应换数据库/Redis 等共享存储，并处理并发更新与幂等问题
- `steps` 统计节点执行次数；暂停节点在恢复时会重新执行，因此会多计一次（示例高金额路径共 6 步）
