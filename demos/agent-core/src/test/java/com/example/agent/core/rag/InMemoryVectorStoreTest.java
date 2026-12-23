package com.example.agent.core.rag;

import com.example.agent.core.memory.HashingEmbedder;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryVectorStoreTest {

    @Test
    void indexesChunksAndSearchesBySimilarity() {
        InMemoryVectorStore store = new InMemoryVectorStore(new HashingEmbedder(256));
        store.add(new Chunk("c1", "d1", "退款政策", 0,
                "订单支付后七天内且未发货可以申请退款。", 0, 18));
        store.add(new Chunk("c2", "d2", "发货与配送", 0,
                "订单支付后一至两个工作日发货，物流信息会更新。", 0, 22));

        assertEquals(2, store.size());
        List<RagHit> hits = store.search("未发货怎么退款", 1);
        assertEquals(1, hits.size());
        assertEquals("c1", hits.get(0).chunk().id());
        assertTrue(hits.get(0).score() > 0);
    }
}
