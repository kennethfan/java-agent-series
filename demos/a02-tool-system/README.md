# A2 · Function Calling 与工具系统

本模块对应系列第 2 篇，演示一个更完整的工具系统：

- `@AgentTool` / `@AgentToolParam` 注解声明工具，自动生成 JSON Schema
- 调用前参数校验：必填、类型、未知字段、枚举取值
- 副作用分级（`READ_ONLY` / `WRITE` / `DESTRUCTIVE`）与幂等标记
- 只读且幂等的工具批量并行（`ParallelToolExecutor`）
- MCP `tools/list` 描述到本地 `ToolDefinition` 的映射（`McpToolAdapter`）

示例业务：订单工具集（查询订单、计算退款、取消订单）。其中 `cancel_order` 是写操作，**不会被示例自动调用**，实际业务中必须经过用户确认。

## 运行

在仓库根目录执行：

```bash
export LLM_API_KEY=sk-xxx
# 可选：默认 https://api.deepseek.com / deepseek-chat
export LLM_BASE_URL=https://api.deepseek.com
export LLM_MODEL=deepseek-chat

mvn -q -DskipTests -pl a02-tool-system -am package exec:java
```

自定义问题：

```bash
mvn -q -DskipTests -pl a02-tool-system -am package exec:java \
  -Dexec.args="查询订单 A1001 的状态，并计算因 DAMAGED 可退款多少。"
```

## 离线测试

在仓库根目录执行：

```bash
mvn -q -o test
```

A2 相关测试：

- `AnnotatedToolFactoryTest`：Schema 生成、必填/类型/未知字段/枚举校验
- `ParallelToolExecutorTest`：只读幂等并行、含写操作整批串行、结果保序
- `McpToolAdapterTest`：MCP `tools/list` → `ToolDefinition` 映射
- `OrderToolsAgentTest`：注解工具在 Agent 循环中端到端工作、错误回填为 tool 消息

## 代码位置

| 文件 | 作用 |
|---|---|
| `agent-core/.../annotation/AgentTool.java` | 工具方法注解（名称 / 描述 / 副作用 / 幂等） |
| `agent-core/.../annotation/AgentToolParam.java` | 工具参数注解 |
| `agent-core/.../tool/SideEffect.java` | 副作用分级 |
| `agent-core/.../tool/ToolAttributes.java` | 工具执行属性接口 |
| `agent-core/.../tool/AnnotatedTool.java` | 校验、转换并调用被注解的方法 |
| `agent-core/.../tool/AnnotatedToolFactory.java` | 扫描注解、生成工具与 JSON Schema |
| `agent-core/.../tool/ParallelToolExecutor.java` | 只读幂等批量并行 / 否则串行 |
| `agent-core/.../tool/McpToolAdapter.java` | MCP 工具描述适配 |
| `a02-tool-system/.../OrderTools.java` | 订单示例工具集 |
| `a02-tool-system/.../Main.java` | 命令行入口 |

## 安全提示

- 工具执行实际发生在本地 Java 代码中，模型只提出调用建议
- 写操作 / 高危操作不要自动重试，更不能绕过用户确认
- 注解工厂目前只支持基础类型与枚举；复杂类型请手写 `Tool`，或扩展工厂
