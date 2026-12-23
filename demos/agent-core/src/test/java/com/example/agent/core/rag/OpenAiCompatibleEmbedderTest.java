package com.example.agent.core.rag;

import com.example.agent.core.llm.LlmException;
import com.example.agent.core.memory.Embedder;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenAiCompatibleEmbedderTest {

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
    void postsEmbeddingRequestAndParsesVector() {
        server.stubFor(post(urlEqualTo("/embeddings"))
                .withHeader("Authorization", equalTo("Bearer test-key"))
                .withHeader("Content-Type", containing("application/json"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"data\":[{\"embedding\":[0.5,-0.25,0.125]}]}")));

        Embedder embedder = new OpenAiCompatibleEmbedder(
                "http://localhost:" + server.port() + "/", "test-key", "embed-model");
        float[] vector = embedder.embed("你好");

        assertArrayEquals(new float[]{0.5f, -0.25f, 0.125f}, vector, 0.0001f);
        server.verify(postRequestedFor(urlEqualTo("/embeddings"))
                .withHeader("Authorization", equalTo("Bearer test-key"))
                .withRequestBody(containing("\"model\":\"embed-model\""))
                .withRequestBody(containing("\"input\":\"你好\"")));
    }

    @Test
    void throwsOnHttpError() {
        server.stubFor(post(urlEqualTo("/embeddings"))
                .willReturn(aResponse().withStatus(401).withBody("{\"error\":\"bad key\"}")));

        Embedder embedder = new OpenAiCompatibleEmbedder(
                "http://localhost:" + server.port(), "bad-key", "embed-model");

        LlmException ex = assertThrows(LlmException.class, () -> embedder.embed("hi"));
        assertTrue(ex.getMessage().contains("HTTP 401"));
        assertTrue(ex.getMessage().contains("bad key"));
    }

    @Test
    void throwsOnMissingData() {
        server.stubFor(post(urlEqualTo("/embeddings"))
                .willReturn(aResponse().withStatus(200).withBody("{}")));

        Embedder embedder = new OpenAiCompatibleEmbedder(
                "http://localhost:" + server.port(), "test-key", "embed-model");

        LlmException ex = assertThrows(LlmException.class, () -> embedder.embed("hi"));
        assertTrue(ex.getMessage().contains("缺少 data"));
    }
}
