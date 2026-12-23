package com.example.agent.core.rag;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeywordRerankerTest {

    @Test
    void reranksByQueryTermCoverage() {
        Chunk a = new Chunk("a", "d", "退款政策", 0, "退款需要审核。", 0, 7);
        Chunk b = new Chunk("b", "d", "退款政策", 1, "已发货订单需要在收货后走退货流程。", 0, 16);

        List<RagHit> result = new KeywordReranker().rerank(
                "已发货订单怎么退货",
                List.of(new RagHit(a, 0.95), new RagHit(b, 0.80)),
                2);

        assertEquals("b", result.get(0).chunk().id());
        assertEquals(2, result.size());
        assertTrue(result.get(0).score() > result.get(1).score());
    }
}
