package com.example.agent.a11.langgraph4j;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RefundGraphSampleTest {

    @Test
    void runsExplicitStateGraphAndReturnsFinalState() throws Exception {
        assertEquals("退款需人工审批", RefundGraphSample.run("我要退款"));
        assertEquals("普通咨询已回复", RefundGraphSample.run("查询订单进度"));
    }
}
