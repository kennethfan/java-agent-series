package com.example.agent.core.llm;

import com.example.agent.core.model.ChatResponse;
import com.example.agent.core.model.Message;
import com.example.agent.core.model.ToolCall;
import com.example.agent.core.model.ToolDefinition;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenAiCompatibleClientTest {

    private WireMockServer server;

    @BeforeEach
    void startServer() {
        server = new WireMockServer(options().dynamicPort());
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop();
    }

    @Test
    void sendsOpenAiCompatibleRequestAndParsesToolCall() {
        String responseBody = """
                {
                  "id": "chatcmpl-1",
                  "choices": [{
                    "index": 0,
                    "message": {
                      "role": "assistant",
                      "content": null,
                      "tool_calls": [{
                        "id": "call_1",
                        "type": "function",
                        "function": {"name": "add", "arguments": "{\\"a\\":2,\\"b\\":3}"}
                      }]
                    },
                    "finish_reason": "tool_calls"
                  }],
                  "usage": {"prompt_tokens": 10, "completion_tokens": 5, "total_tokens": 15}
                }
                """;
        server.stubFor(post(urlEqualTo("/chat/completions"))
                .withHeader("Authorization", equalTo("Bearer test-key"))
                .withHeader("Content-Type", containing("application/json"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(responseBody)));

        OpenAiCompatibleClient client = new OpenAiCompatibleClient(
                "http://localhost:" + server.port() + "/", "test-key", "deepseek-chat");

        ObjectMapper mapper = new ObjectMapper();
        ObjectNode schema = mapper.createObjectNode().put("type", "object");
        ChatResponse response = client.chat(
                List.of(Message.user("2+3 等于几")),
                List.of(ToolDefinition.of("add", "两数相加", schema)));

        Message message = response.firstMessage();
        assertEquals("assistant", message.role());
        assertEquals(1, message.toolCalls().size());
        ToolCall call = message.toolCalls().get(0);
        assertEquals("call_1", call.id());
        assertEquals("function", call.type());
        assertEquals("add", call.function().name());
        assertEquals("{\"a\":2,\"b\":3}", call.function().arguments());
        assertEquals(15, response.usage().totalTokens());

        server.verify(postRequestedFor(urlEqualTo("/chat/completions"))
                .withHeader("Authorization", equalTo("Bearer test-key"))
                .withRequestBody(containing("\"model\":\"deepseek-chat\""))
                .withRequestBody(containing("\"role\":\"user\""))
                .withRequestBody(containing("\"name\":\"add\"")));
    }

    @Test
    void throwsLlmExceptionWithStatusAndBodyOnNon2xx() {
        server.stubFor(post(urlEqualTo("/chat/completions"))
                .willReturn(aResponse().withStatus(401).withBody("{\"error\":\"invalid key\"}")));

        OpenAiCompatibleClient client = new OpenAiCompatibleClient(
                "http://localhost:" + server.port(), "bad-key", "deepseek-chat");

        LlmException ex = assertThrows(LlmException.class,
                () -> client.chat(List.of(Message.user("hi")), List.of()));
        assertTrue(ex.getMessage().contains("HTTP 401"));
        assertTrue(ex.getMessage().contains("invalid key"));
    }
}
