# A1 · 一个 Agent 的本质：模型 + 工具 + 循环

本模块对应系列第 1 篇，演示最小 Agent 的完整闭环：

1. 把「消息 + 工具声明」发给模型
2. 模型返回 `tool_calls`
3. 本地执行工具（`add`、`current_time`），按 `tool_call_id` 回填 `tool` 消息
4. 再次请求模型，直到模型不再请求工具、给出最终回答

## 运行

在仓库根目录执行：

```bash
export LLM_API_KEY=sk-xxx
# 可选：默认 https://api.deepseek.com / deepseek-chat
export LLM_BASE_URL=https://api.deepseek.com
export LLM_MODEL=deepseek-chat

mvn -q -DskipTests -pl a01-minimal-agent -am package exec:java
```

自定义问题：

```bash
mvn -q -DskipTests -pl a01-minimal-agent -am package exec:java \
  -Dexec.args="现在是几点？另外帮我算一下 17 + 25。"
```

## 离线测试

在仓库根目录执行：

```bash
mvn -q -o -pl agent-core,a01-minimal-agent test
```

测试不访问外网：

- `AgentLoopTest`：用脚本化 `ChatModel` 验证「请求工具 → 回填结果 → 最终回答」
- `ToolRegistryTest`：未知工具、非法 JSON、工具异常都转成模型可见的 `ERROR` 文本
- `OpenAiCompatibleClientTest`：用 WireMock 校验请求头、请求体与响应解析
- `MinimalAgentTest`：用真实 `AddTool` 走通一遍 A1 的工具循环

## 代码位置

| 文件 | 作用 |
|---|---|
| `agent-core/.../model/Message.java` | 消息模型（OpenAI 协议字段） |
| `agent-core/.../model/ToolCall.java` | 模型返回的工具调用 |
| `agent-core/.../model/ToolDefinition.java` | 发给模型的工具声明 |
| `agent-core/.../llm/OpenAiCompatibleClient.java` | JDK HttpClient + Jackson 调用 `/chat/completions` |
| `agent-core/.../tool/Tool.java` | 工具接口 |
| `agent-core/.../tool/ToolRegistry.java` | 注册、导出声明、执行并兜底异常 |
| `agent-core/.../agent/Agent.java` | 最小 Agent 循环与步数上限 |
| `a01-minimal-agent/.../AddTool.java` | 加法工具 |
| `a01-minimal-agent/.../TimeTool.java` | 当前时间工具 |
| `a01-minimal-agent/.../Main.java` | 命令行入口 |

## 安全提示

- 不要在任何代码、脚本或提交里写死 API Key
- 这是教学用的最小实现：没有重试、没有流式、没有评测、没有工具权限控制，这些分别在 A8 / A10 / A9 展开
