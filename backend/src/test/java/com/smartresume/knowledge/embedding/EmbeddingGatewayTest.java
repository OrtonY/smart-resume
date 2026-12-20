package com.smartresume.knowledge.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.smartresume.ai.dto.EmbeddingSettings;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class EmbeddingGatewayTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void ollamaEmbedUsesNativeBatchEndpointAndParsesVectors() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        server = startServer("/api/embed", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(exchange, 200, "{\"embeddings\":[[0.1,0.2,0.3],[0.4,0.5,0.6]]}");
        });
        EmbeddingSettings settings = new EmbeddingSettings(
            "Ollama", "http://127.0.0.1:" + server.getAddress().getPort() + "/v1", null, "qwen3-embedding:0.6b", 3
        );
        EmbeddingGateway gateway = new EmbeddingGateway(null, new JsonMapper());

        EmbeddingResult result = gateway.embed(settings, List.of("alpha", "beta"));

        assertThat(result.dimensions()).isEqualTo(3);
        assertThat(result.model()).isEqualTo("qwen3-embedding:0.6b");
        assertThat(result.vectors()).hasSize(2);
        assertThat(result.vectors().get(0)).containsExactly(0.1f, 0.2f, 0.3f);
        assertThat(result.vectors().get(1)).containsExactly(0.4f, 0.5f, 0.6f);
        assertThat(requestBody.get()).contains("\"model\":\"qwen3-embedding:0.6b\"");
        assertThat(requestBody.get()).contains("\"input\":[\"alpha\",\"beta\"]");
    }

    @Test
    void openAiEmbedUsesV1EndpointAuthAndSortsByIndex() throws Exception {
        AtomicReference<String> auth = new AtomicReference<>();
        AtomicReference<String> requestBody = new AtomicReference<>();
        server = startServer("/v1/embeddings", exchange -> {
            auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(exchange, 200, "{\"data\":["
                + "{\"index\":1,\"embedding\":[4.0,5.0]},"
                + "{\"index\":0,\"embedding\":[1.0,2.0]}]}");
        });
        EmbeddingSettings settings = new EmbeddingSettings(
            "OpenAI", "http://127.0.0.1:" + server.getAddress().getPort(), "sk-test", "text-embedding-3-small", 2
        );
        EmbeddingGateway gateway = new EmbeddingGateway(null, new JsonMapper());

        EmbeddingResult result = gateway.embed(settings, List.of("first", "second"));

        assertThat(auth.get()).isEqualTo("Bearer sk-test");
        assertThat(requestBody.get()).contains("\"dimensions\":2");
        assertThat(requestBody.get()).contains("\"input\":[\"first\",\"second\"]");
        assertThat(result.vectors().get(0)).containsExactly(1.0f, 2.0f);
        assertThat(result.vectors().get(1)).containsExactly(4.0f, 5.0f);
    }

    @Test
    void configuredDimensionMismatchFailsClearly() throws Exception {
        server = startServer("/api/embed", exchange -> respond(exchange, 200, "{\"embeddings\":[[0.1,0.2,0.3]]}"));
        EmbeddingSettings settings = new EmbeddingSettings(
            "Ollama", "http://127.0.0.1:" + server.getAddress().getPort(), null, "qwen3-embedding:0.6b", 4
        );
        EmbeddingGateway gateway = new EmbeddingGateway(null, new JsonMapper());

        assertThatThrownBy(() -> gateway.embed(settings, List.of("alpha")))
            .isInstanceOf(EmbeddingException.class)
            .hasMessageContaining("dimension mismatch");
    }

    @Test
    void httpErrorIsReportedWithStatusAndBody() throws Exception {
        server = startServer("/api/embed", exchange -> respond(exchange, 500, "{\"error\":\"model exploded\"}"));
        EmbeddingSettings settings = new EmbeddingSettings(
            "Ollama", "http://127.0.0.1:" + server.getAddress().getPort(), null, "qwen3-embedding:0.6b", null
        );
        EmbeddingGateway gateway = new EmbeddingGateway(null, new JsonMapper());

        assertThatThrownBy(() -> gateway.embed(settings, List.of("alpha")))
            .isInstanceOf(EmbeddingException.class)
            .hasMessageContaining("HTTP 500")
            .hasMessageContaining("model exploded");
    }

    @Test
    void queryEmbeddingIsCachedByModelAndQueryText() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        server = startServer("/api/embed", exchange -> {
            calls.incrementAndGet();
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(exchange, 200, "{\"embeddings\":[[0.1,0.2]]}");
        });
        EmbeddingSettings settings = new EmbeddingSettings(
            "Ollama", "http://127.0.0.1:" + server.getAddress().getPort(), null, "qwen3-embedding:0.6b", 2
        );
        EmbeddingGateway gateway = new EmbeddingGateway(null, new JsonMapper());

        EmbeddingResult first = gateway.embedQuery(settings, "  cache design  ");
        EmbeddingResult second = gateway.embedQuery(settings, "cache design");
        EmbeddingResult other = gateway.embedQuery(settings, "vector index");

        assertThat(first.vectors()).hasSize(1);
        assertThat(second.vectors()).hasSize(1);
        assertThat(other.vectors()).hasSize(1);
        assertThat(calls.get()).isEqualTo(2);
        assertThat(requestBody.get()).contains("\"input\":[\"vector index\"]");
    }

    @Test
    void vectorLiteralIsStable() {
        assertThat(EmbeddingGateway.toVectorLiteral(new float[] {0.25f, -1.5f, 3.0f}))
            .isEqualTo("[0.25,-1.5,3.0]");
    }

    private HttpServer startServer(String path, MyHandler handler) throws IOException {
        HttpServer newServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        newServer.createContext(path, exchange -> {
            try {
                handler.handle(exchange);
            } finally {
                exchange.close();
            }
        });
        newServer.start();
        return newServer;
    }

    private void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    @FunctionalInterface
    private interface MyHandler {
        void handle(HttpExchange exchange) throws IOException;
    }
}
