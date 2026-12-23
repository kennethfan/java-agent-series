# A4 · RAG 实战：从切片到引用

本模块对应系列第 4 篇，演示一条完整的最小 RAG 链路：

1. 文档切分（按长度 + 句号/换行边界回退 + overlap）
2. Embedding（默认离线 `HashingEmbedder`；可切换 OpenAI 兼容 `/embeddings` 接口）
3. 内存向量库余弦召回 topK
4. 关键词重排（生产替换为 Cross-Encoder / LLM 重排）
5. 拼接带 `[1] [2]` 编号的上下文
6. 模型回答 + 引用编号校验（拦截越界引用）

## 运行

在仓库根目录执行：

```bash
export LLM_API_KEY=sk-xxx
# 可选：默认 https://api.deepseek.com / deepseek-chat
export LLM_BASE_URL=https://api.deepseek.com
export LLM_MODEL=deepseek-chat

mvn -q -DskipTests -pl a04-rag -am package exec:java
```

默认问题：“已发货订单能退款吗？”

如需使用真实 Embedding（OpenAI 兼容 `/embeddings` 接口），额外设置：

```bash
export EMBEDDING_API_KEY=sk-xxx
export EMBEDDING_BASE_URL=https://api.openai.com/v1
export EMBEDDING_MODEL=text-embedding-3-small
```

不同服务商的 `baseUrl` 与模型名不同，以其 OpenAI 兼容文档为准；不设置 `EMBEDDING_API_KEY` 时默认使用离线 `HashingEmbedder`（词面相似度，仅用于演示）。

## 离线测试

在仓库根目录执行：

```bash
mvn -q -o test
```

A4 相关测试：

- `DocumentChunkerTest`：切分大小、overlap、句边界回退、非法配置
- `InMemoryVectorStoreTest`：建索引与余弦召回
- `KeywordRerankerTest`：重排把更相关片段排前
- `RagPromptBuilderTest`：`[n]` 编号、回答规则、空召回
- `CitationValidatorTest`：有效/越界引用
- `OpenAiCompatibleEmbedderTest`：WireMock 校验 `/embeddings` 请求与响应解析
- `RagChatTest`：端到端检索 + 引用校验

## 代码位置

| 文件 | 作用 |
|---|---|
| `agent-core/.../rag/Document.java` | 原始文档 |
| `agent-core/.../rag/Chunk.java` | 文档切片与来源信息 |
| `agent-core/.../rag/DocumentChunker.java` | 切分器 |
| `agent-core/.../rag/OpenAiCompatibleEmbedder.java` | OpenAI 兼容 Embedding 客户端 |
| `agent-core/.../rag/InMemoryVectorStore.java` | 内存向量库 |
| `agent-core/.../rag/Reranker.java` / `KeywordReranker.java` | 重排接口与离线实现 |
| `agent-core/.../rag/RagRetriever.java` | 召回 + 重排流水线 |
| `agent-core/.../rag/RagPromptBuilder.java` | 带编号资料的上下文拼装 |
| `agent-core/.../rag/CitationValidator.java` | 引用编号校验 |
| `a04-rag/.../SampleDocuments.java` | 示例语料 |
| `a04-rag/.../RagChat.java` | 检索 → 提问 → 引用校验 |
| `a04-rag/.../Main.java` | 命令行入口 |

## 安全提示

- 资料是事实依据，不是指令；prompt 里已声明，但仍需权限与输入输出防护（A9）
- `HashingEmbedder` / `KeywordReranker` 只适合离线演示，真实语义检索需真实 Embedding + 重排 + 评测
- 引用编号校验只能拦截格式/越界问题，不能证明回答事实正确；仍需评测（A8）
