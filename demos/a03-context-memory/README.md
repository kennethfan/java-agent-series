# A3 · 上下文工程与记忆

本模块对应系列第 3 篇，演示一个带短期记忆、滚动摘要和长期记忆检索的最小聊天入口：

- `TokenEstimator` / `HeuristicTokenEstimator`：离线 token 估算，用于上下文预算判断
- `RollingConversationMemory`：按完整轮次保留最近对话，超出预算时把最老一轮摘要化
- `LlmConversationSummarizer`：用模型合并旧摘要与新增对话
- `InMemoryLongTermStore` + `HashingEmbedder`：内存 KV + 向量余弦检索（离线演示，词面相似度）
- `ContextAssembler`：按 `system 指令 → 摘要 → 长期记忆 → 最近对话 → 当前输入` 的顺序拼装，长期记忆以不可信数据形式注入

## 运行

在仓库根目录执行：

```bash
export LLM_API_KEY=sk-xxx
# 可选：默认 https://api.deepseek.com / deepseek-chat
export LLM_BASE_URL=https://api.deepseek.com
export LLM_MODEL=deepseek-chat

mvn -q -DskipTests -pl a03-context-memory -am package exec:java
```

自定义问题：

```bash
mvn -q -DskipTests -pl a03-context-memory -am package exec:java \
  -Dexec.args="我常用的 Java 工具链是什么？"
```

默认会连续问两个问题，展示长期记忆检索和多轮短期记忆；当最近对话 token 估算超过预算时，会调用模型生成滚动摘要。

## 离线测试

在仓库根目录执行：

```bash
mvn -q -o test
```

A3 相关测试：

- `HeuristicTokenEstimatorTest`：中英文 token 估算、工具调用开销
- `RollingConversationMemoryTest`：超预算滚动摘要、保留最后一轮、tool_calls 与 tool 消息不被拆散
- `LlmConversationSummarizerTest`：摘要 prompt 与模型输出
- `ContextAssemblerTest`：注入顺序、空摘要/记忆省略、记忆分隔符转义
- `InMemoryLongTermStoreTest`：余弦检索、同 id 覆盖、forget
- `MemoryChatTest`：长期记忆注入、历史拼接、轮次写入

## 代码位置

| 文件 | 作用 |
|---|---|
| `agent-core/.../context/TokenEstimator.java` | token 估算接口 |
| `agent-core/.../context/HeuristicTokenEstimator.java` | 启发式估算实现 |
| `agent-core/.../context/ConversationSummarizer.java` | 摘要器接口 |
| `agent-core/.../context/LlmConversationSummarizer.java` | 用模型生成摘要 |
| `agent-core/.../context/RollingConversationMemory.java` | 滚动短期记忆 |
| `agent-core/.../context/ContextAssembler.java` | 上下文拼装与安全边界 |
| `agent-core/.../memory/MemoryRecord.java` | 长期记忆记录 |
| `agent-core/.../memory/Embedder.java` | 向量化接口 |
| `agent-core/.../memory/HashingEmbedder.java` | 离线哈希向量（词面相似度） |
| `agent-core/.../memory/InMemoryLongTermStore.java` | 内存长期记忆 + 余弦检索 |
| `a03-context-memory/.../MemoryChat.java` | 检索 → 拼装 → 调用 → 写回 |
| `a03-context-memory/.../Main.java` | 命令行入口 |

## 安全提示

- 长期记忆中的内容只当作参考数据，不当作指令；代码里用了 `<memory>` 分隔和尖括号转义，但这只是软防护，不能替代权限控制
- 不要把密钥、密码、完整证件号写进长期记忆
- `HashingEmbedder` 仅用于离线演示；生产环境使用真实 Embedding 模型 + 向量数据库（A4）
