package com.example.agent.a04;

import com.example.agent.core.llm.ChatModel;
import com.example.agent.core.llm.OpenAiCompatibleClient;
import com.example.agent.core.memory.Embedder;
import com.example.agent.core.memory.HashingEmbedder;
import com.example.agent.core.rag.Chunk;
import com.example.agent.core.rag.Document;
import com.example.agent.core.rag.DocumentChunker;
import com.example.agent.core.rag.InMemoryVectorStore;
import com.example.agent.core.rag.KeywordReranker;
import com.example.agent.core.rag.OpenAiCompatibleEmbedder;
import com.example.agent.core.rag.RagHit;
import com.example.agent.core.rag.RagPromptBuilder;
import com.example.agent.core.rag.RagRetriever;

import java.util.List;

/**
 * A4 最小可运行入口：切分 → Embedding → 召回 → 重排 → 带引用回答。
 *
 * <p>默认使用离线 HashingEmbedder；设置 EMBEDDING_API_KEY、EMBEDDING_BASE_URL、
 * EMBEDDING_MODEL 后切换为 OpenAI 兼容的 /embeddings 接口。</p>
 */
public class Main {

    public static void main(String[] args) {
        String apiKey = System.getenv("LLM_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("缺少环境变量 LLM_API_KEY，示例不会发起真实调用。");
            System.err.println("用法（在仓库根目录执行）：");
            System.err.println("  LLM_API_KEY=sk-xxx mvn -q -DskipTests -pl a04-rag -am package exec:java");
            System.exit(1);
        }
        String baseUrl = envOrDefault("LLM_BASE_URL", "https://api.deepseek.com");
        String modelName = envOrDefault("LLM_MODEL", "deepseek-chat");
        ChatModel chatModel = new OpenAiCompatibleClient(baseUrl, apiKey, modelName);

        Embedder embedder = buildEmbedder();
        List<Document> documents = SampleDocuments.load();
        DocumentChunker chunker = new DocumentChunker(80, 15);
        InMemoryVectorStore store = new InMemoryVectorStore(embedder);
        int chunkCount = 0;
        for (Document document : documents) {
            List<Chunk> chunks = chunker.chunk(document);
            store.addAll(chunks);
            chunkCount += chunks.size();
        }

        RagRetriever retriever = new RagRetriever(store, new KeywordReranker());
        RagChat ragChat = new RagChat(chatModel, retriever, new RagPromptBuilder(),
                "你是严谨的资料问答助手，回答简洁，使用中文。");

        String question = args.length > 0 ? String.join(" ", args) : "已发货订单能退款吗？";
        RagChat.Answer answer = ragChat.ask(question, 5, 3);

        System.out.println("文档数：" + documents.size() + "，chunk 数：" + chunkCount
                + "，向量维度：" + embedder.embed("dimension-check").length);
        System.out.println("问题：" + question);
        System.out.println("召回并重排后的片段：");
        for (int i = 0; i < answer.hits().size(); i++) {
            RagHit hit = answer.hits().get(i);
            System.out.printf("[%d] %s score=%.3f%n%s%n",
                    i + 1, hit.chunk().sourceLabel(), hit.score(), hit.chunk().text());
        }
        System.out.println("回答：" + answer.text());
        System.out.println("引用编号：" + answer.citations().cited()
                + "，越界引用：" + answer.citations().invalid());
    }

    private static Embedder buildEmbedder() {
        String embeddingKey = System.getenv("EMBEDDING_API_KEY");
        if (embeddingKey != null && !embeddingKey.isBlank()) {
            String embeddingBase = System.getenv("EMBEDDING_BASE_URL");
            String embeddingModel = System.getenv("EMBEDDING_MODEL");
            if (embeddingBase == null || embeddingBase.isBlank()
                    || embeddingModel == null || embeddingModel.isBlank()) {
                System.err.println("设置 EMBEDDING_API_KEY 时还需设置 EMBEDDING_BASE_URL 与 EMBEDDING_MODEL");
                System.exit(1);
            }
            System.out.println("Embedding：OpenAI 兼容接口 " + embeddingModel);
            return new OpenAiCompatibleEmbedder(embeddingBase, embeddingKey, embeddingModel);
        }
        System.out.println("Embedding：离线 HashingEmbedder（词面相似度，仅用于演示）");
        return new HashingEmbedder(256);
    }

    private static String envOrDefault(String key, String fallback) {
        String value = System.getenv(key);
        return (value == null || value.isBlank()) ? fallback : value;
    }
}
