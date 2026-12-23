# A13 · 前沿与评估基准

本模块对应系列第 13 篇（扩展篇收官）：用可离线运行的 Java 代码演示 **MCP / A2A / AG-UI 的协议形状**、**Computer Use 与多模态输入护栏**、以及 **SWE-bench / τ-bench / WebArena 与 pass@k**。

> 定位：协议与评测的“形状实验室”，不是完整协议实现。真实 MCP 服务端见番外 X1；官方规范持续演进，写生产接入前请以官方文档为准：
> - MCP：<https://modelcontextprotocol.io/specification/latest>
> - A2A：<https://a2a-protocol.org/latest/specification/>
> - AG-UI 事件：<https://docs.ag-ui.com/concepts/events>
> - SWE-bench：<https://www.swebench.com/> · τ-bench：<https://github.com/sierra-research/tau-bench> · WebArena：<https://webarena.dev/>

## 组成

| 类 | 内容 | 边界 / 说明 |
|---|---|---|
| `JsonRpc2` | JSON-RPC 2.0 request / notification / result / error 构建与请求校验；标准错误码 | 最小信封工具，不实现传输与批量请求 |
| `McpBridge` | 把 A2 `ToolRegistry` 暴露为 MCP 形状：`initialize`、`notifications/initialized`、`tools/list`（`inputSchema`）、`tools/call`（`content` + `isError`）；版本协商示例 | 内存桥；不含 stdio / Streamable HTTP / OAuth / resources / prompts / sampling / elicitation；协议版本集合为演示值 |
| `A2aTaskBoard` | A2A 任务状态机：`WORKING → INPUT_REQUIRED → WORKING → COMPLETED`，`FAILED` / `CANCELED`；上下文、消息、产物、Agent Card 文档示例 | 仅内存操作语义；A2A v1.x 的 JSON-RPC / REST / gRPC 绑定、SSE 流、push notification、发现与认证未实现；方法名不冒充 wire method |
| `AgUiEvents` | AG-UI 形状事件 `RUN_STARTED`、`TEXT_MESSAGE_*`、`TOOL_CALL_*`、`RUN_FINISHED`/`RUN_ERROR`；SSE `data:` 编码；事件回放校验（文本聚合、工具参数拼装、顺序错误检测） | 核心子集演示；不实现前端/SDK、`STATE_*`/`STEP_*`/activity/subagent 等完整事件目录与中断协议 |
| `MultimodalContent` | OpenAI 兼容 content parts：`text` + `image_url`（data URL、`detail`）；图片媒体类型与 Base64/大小校验（解码后 ≤5MB） | 只构造消息、不调用模型；Agent Core 的 `Message` 当前为文本模型，接入多模态需扩展内容表示 |
| `ComputerUseGuard` | 网格坐标 `[0, gridWidth-1]` 到屏幕像素映射（边界 clamp）；文本长度/控制字符校验、按键组合白名单、等待上限 | 不捕获屏幕、不控制鼠标键盘、不调用 OS；不是完整 Computer Use 沙箱 |
| `BenchmarkCatalog` | 三个基准卡片：SWE-bench Verified、τ-bench、WebArena（评测对象、单位、主指标、覆盖、局限） | 只放稳定元数据，不写会过期的排行榜分数 |
| `PassAtK` | pass@k 无偏估计：`1 - C(n-c,k)/C(n,k)` | 与 τ-bench 的 `pass^k`（k 次独立尝试全部成功）不是同一指标；未实现置信区间 |
| `Main` | 离线演示入口（无需 Key、不访问网络），顺序打印上述五组结果 | 确定性输出，供快速理解协议形状 |

## 工具/协议演示重点

- **MCP**：工具执行错误放在 `result.isError=true` 的内容里；未知方法/参数错误放在 JSON-RPC `error` 对象；notification 不应有响应。
- **A2A**：`INPUT_REQUIRED` 让任务暂停等待用户补充信息；终态任务不可再取消/完成；上下文不匹配拒绝；产物用 `Artifact` 表达。
- **AG-UI**：事件是 UI 状态的增量事实；回放器把 `TEXT_MESSAGE_CONTENT.delta` 拼成文本、把 `TOOL_CALL_ARGS.delta` 拼成参数，提前到达的 content 会被拒绝；`RUN_ERROR` 记录错误。
- **Computer Use**：模型返回的网格坐标先做范围校验再映射，越界坐标（如 `x=1000`）拒绝；危险按键与超长/含控制字符文本拒绝。

## 运行

```bash
# 离线测试（仓库根目录；A13 11 个测试）
cd demos
mvn -q -o test

# 离线演示输出（无需 Key、不访问网络）
mvn -q -o -DskipTests -pl a13-frontier -am package exec:java
```

## 测试（11 个）

- `McpBridgeTest`（2）：initialize 版本协商、tools/list、tools/call 成功/工具错误 `isError`；notification 返回 null、未知方法/未知工具/非法请求错误码
- `A2aTaskBoardTest`（2）：input-required 往返→完成、查询与 Agent Card；非法转换、终态操作、上下文不匹配、取消
- `AgUiEventsTest`（2）：事件顺序、SSE 帧编码、回放文本与工具参数；非法顺序、`RUN_ERROR`、重复/缺失字段
- `MultimodalComputerUseTest`（2）：多模态 content parts 形状与图片校验；坐标映射/越界、文本/按键/等待校验
- `BenchmarkPassAtKTest`（2）：基准卡片唯一性与查表；pass@k 公式值、边界与非法参数
- `FrontierDemoTest`（1）：离线 `Main.run` 输出关键断言

## 局限与生产提醒

- 本模块是**协议形状与护栏演示**，不应直接作为协议 SDK 使用；生产接入使用官方/社区 SDK 并核对当前规范版本、安全与认证模型；协议版本与字段可能随规范更新而变化。
- 基准分数依赖模型、harness、工具与环境；本模块不发布分数、不做排名。评估自己的 Agent 时需自建任务集、固定环境与多次运行统计，并警惕污染与过拟合。
- Computer Use 与多模态涉及真实屏幕操作、隐私截图、提示注入与高成本；离线示例只演示坐标/动作校验，生产应使用专用受限 VM/账户、动作审批、可中断循环、审计与数据最小化。
