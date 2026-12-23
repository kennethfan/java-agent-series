package com.example.agent.a13;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrontierDemoTest {

    @Test
    void offlineDemoCoversProtocolsMultimodalAndBenchmarksWithoutNetwork() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(bytes, true, StandardCharsets.UTF_8);
        Main.run(new ObjectMapper(), out);
        String output = bytes.toString(StandardCharsets.UTF_8);

        assertTrue(output.contains("=== 1. MCP 形状"), output);
        assertTrue(output.contains("protocolVersion=2025-06-18"), output);
        assertTrue(output.contains("isError=false"), output);
        assertTrue(output.contains("notification response=null"), output);
        assertTrue(output.contains("unknown method error=-32601"), output);
        assertTrue(output.contains("=== 2. A2A 形状"), output);
        assertTrue(output.contains("state=INPUT_REQUIRED"), output);
        assertTrue(output.contains("state=COMPLETED"), output);
        assertTrue(output.contains("=== 3. AG-UI 形状"), output);
        assertTrue(output.contains("data: {\"type\":\"RUN_STARTED\""), output);
        assertTrue(output.contains("replay: text=正在查询 订单 ORD-1001"), output);
        assertTrue(output.contains("=== 4. 多模态 content parts"), output);
        assertTrue(output.contains("data:image/png;base64,iVBORw0KGgo="), output);
        assertTrue(output.contains("pixel=(960,540)"), output);
        assertTrue(output.contains("越界拒绝"), output);
        assertTrue(output.contains("=== 5. 基准卡片与 pass@k"), output);
        assertTrue(output.contains("swe-bench-verified"), output);
        assertTrue(output.contains("pass@2 (n=10, c=3) = 0.5333"), output);
        assertFalse(output.contains("Exception"), output);
    }
}
