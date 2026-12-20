package com.smartresume.knowledge.embedding;

import com.smartresume.ai.dto.EmbeddingSettings;
import com.smartresume.ai.service.AiConfigurationService;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Small provider adapter for embedding calls. It deliberately does not go through the chat
 * memory pipeline: embeddings are stateless infrastructure calls, not chat turns.
 *
 * <p>Supported vendors:
 * <ul>
 *   <li>Ollama - native batch endpoint {@code POST /api/embed}</li>
 *   <li>OpenAI - OpenAI-compatible {@code POST /v1/embeddings}</li>
 * </ul>
 */
@Component
public class EmbeddingGateway {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingGateway.class);
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(180);
    private static final int QUERY_CACHE_MAX_ENTRIES = 128;

    private final AiConfigurationService aiConfigurationService;
    private final JsonMapper jsonMapper;
    private final HttpClient httpClient;
    private final Map<QueryCacheKey, EmbeddingResult> queryCache = Collections.synchronizedMap(
        new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<QueryCacheKey, EmbeddingResult> eldest) {
                return size() > QUERY_CACHE_MAX_ENTRIES;
            }
        }
    );

    public EmbeddingGateway(AiConfigurationService aiConfigurationService, JsonMapper jsonMapper) {
        this.aiConfigurationService = aiConfigurationService;
        this.jsonMapper = jsonMapper;
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    }

    public EmbeddingSettings getSettings(long userId) {
        return aiConfigurationService.getEmbeddingSettings(userId);
    }

    public boolean isConfigured(long userId) {
        return getSettings(userId).configured();
    }

    public EmbeddingResult embed(long userId, List<String> inputs) {
        EmbeddingSettings settings = getSettings(userId);
        if (!settings.configured()) {
            throw new EmbeddingException("Embedding is not configured for this user");
        }
        return embed(settings, inputs);
    }

    public EmbeddingResult embed(EmbeddingSettings settings, List<String> inputs) {
        if (inputs == null || inputs.isEmpty()) {
            return new EmbeddingResult(List.of(), settings.modelName(), settings.dimensions() == null ? 0 : settings.dimensions());
        }
        String vendor = settings.vendor();
        if ("Ollama".equalsIgnoreCase(vendor)) {
            return embedWithOllama(settings, inputs);
        }
        if ("OpenAI".equalsIgnoreCase(vendor)) {
            return embedWithOpenAi(settings, inputs);
        }
        throw new EmbeddingException("Unsupported embedding vendor: " + vendor);
    }

    /**
     * Embeds a single search query, reusing a bounded LRU cache of successful query vectors.
     * Retrieval calls this for every chat turn; repeated or retried questions should not pay
     * another provider round-trip. Failed calls are never cached.
     */
    public EmbeddingResult embedQuery(EmbeddingSettings settings, String query) {
        if (query == null || query.isBlank()) {
            return new EmbeddingResult(List.of(), settings.modelName(), settings.dimensions() == null ? 0 : settings.dimensions());
        }
        String normalized = query.strip();
        QueryCacheKey key = new QueryCacheKey(
            trimToEmpty(settings.vendor()).toLowerCase(Locale.ROOT),
            trimToEmpty(settings.baseUrl()),
            trimToEmpty(settings.modelName()),
            settings.dimensions(),
            normalized
        );
        EmbeddingResult cached = queryCache.get(key);
        if (cached != null) {
            return cached;
        }
        EmbeddingResult fresh = embed(settings, List.of(normalized));
        queryCache.put(key, fresh);
        return fresh;
    }

    private EmbeddingResult embedWithOllama(EmbeddingSettings settings, List<String> inputs) {
        String root = stripTrailingSlash(trimToEmpty(settings.baseUrl()));
        if (root.isBlank()) {
            root = "http://localhost:11434";
        }
        if (root.endsWith("/v1")) {
            root = root.substring(0, root.length() - 3);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", settings.modelName());
        body.put("input", inputs);
        JsonNode rootNode = postJson(root + "/api/embed", body, null, "Ollama");
        JsonNode embeddings = rootNode.get("embeddings");
        if (embeddings == null || !embeddings.isArray()) {
            throw new EmbeddingException("Ollama embedding response is missing 'embeddings'");
        }
        List<float[]> vectors = new ArrayList<>();
        for (JsonNode vectorNode : embeddings) {
            vectors.add(toVector(vectorNode));
        }
        return validateResult(vectors, inputs.size(), settings);
    }

    private EmbeddingResult embedWithOpenAi(EmbeddingSettings settings, List<String> inputs) {
        String root = stripTrailingSlash(trimToEmpty(settings.baseUrl()));
        if (root.isBlank()) {
            root = "https://api.openai.com";
        }
        if (!root.endsWith("/v1")) {
            root = root + "/v1";
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", settings.modelName());
        body.put("input", inputs);
        if (settings.dimensions() != null && settings.dimensions() > 0) {
            body.put("dimensions", settings.dimensions());
        }
        JsonNode rootNode = postJson(root + "/embeddings", body, trimToEmpty(settings.apiKey()), "OpenAI");
        JsonNode data = rootNode.get("data");
        if (data == null || !data.isArray()) {
            throw new EmbeddingException("OpenAI embedding response is missing 'data'");
        }
        List<IndexedVector> indexed = new ArrayList<>();
        int position = 0;
        for (JsonNode item : data) {
            JsonNode embeddingNode = item.get("embedding");
            if (embeddingNode == null || !embeddingNode.isArray()) {
                throw new EmbeddingException("OpenAI embedding item is missing 'embedding'");
            }
            int index = item.has("index") ? item.get("index").asInt(position) : position;
            indexed.add(new IndexedVector(index, toVector(embeddingNode)));
            position++;
        }
        indexed.sort(Comparator.comparingInt(IndexedVector::index));
        List<float[]> vectors = indexed.stream().map(IndexedVector::vector).toList();
        return validateResult(vectors, inputs.size(), settings);
    }

    private JsonNode postJson(String url, Map<String, Object> body, String bearerToken, String vendorLabel) {
        final String payload;
        try {
            payload = jsonMapper.writeValueAsString(body);
        } catch (RuntimeException e) {
            throw new EmbeddingException("Failed to serialize embedding request", e);
        }
        HttpRequest.Builder builder;
        try {
            builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            throw new EmbeddingException("Invalid embedding base URL: " + url, e);
        }
        if (bearerToken != null && !bearerToken.isBlank()) {
            builder.header("Authorization", "Bearer " + bearerToken);
        }
        HttpResponse<String> response;
        try {
            response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EmbeddingException(vendorLabel + " embedding request was interrupted", e);
        } catch (IOException e) {
            throw new EmbeddingException(vendorLabel + " embedding request failed: " + e.getMessage(), e);
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            String responseBody = response.body() == null ? "" : response.body();
            throw new EmbeddingException(
                vendorLabel + " embedding request failed with HTTP " + response.statusCode() + ": " + abbreviate(responseBody, 400)
            );
        }
        try {
            return jsonMapper.readTree(response.body());
        } catch (RuntimeException e) {
            throw new EmbeddingException(vendorLabel + " embedding response is not valid JSON", e);
        }
    }

    private EmbeddingResult validateResult(List<float[]> vectors, int expectedCount, EmbeddingSettings settings) {
        if (vectors.size() != expectedCount) {
            throw new EmbeddingException(
                "Embedding response size mismatch: expected " + expectedCount + " vectors, got " + vectors.size()
            );
        }
        int dimensions = vectors.isEmpty() ? 0 : vectors.get(0).length;
        if (dimensions == 0) {
            throw new EmbeddingException("Embedding response contains an empty vector");
        }
        for (float[] vector : vectors) {
            if (vector.length != dimensions) {
                throw new EmbeddingException("Embedding response vectors have inconsistent dimensions");
            }
            for (float value : vector) {
                if (Float.isNaN(value) || Float.isInfinite(value)) {
                    throw new EmbeddingException("Embedding response contains non-finite values");
                }
            }
        }
        Integer configuredDimensions = settings.dimensions();
        if (configuredDimensions != null && configuredDimensions > 0 && configuredDimensions != dimensions) {
            throw new EmbeddingException(
                "Embedding dimension mismatch: configured " + configuredDimensions + ", provider returned " + dimensions
            );
        }
        log.debug("Embedding call succeeded (vendor={}, model={}, count={}, dim={})",
            settings.vendor(), settings.modelName(), vectors.size(), dimensions);
        return new EmbeddingResult(vectors, settings.modelName(), dimensions);
    }

    private float[] toVector(JsonNode vectorNode) {
        if (vectorNode == null || !vectorNode.isArray()) {
            throw new EmbeddingException("Embedding vector is not an array");
        }
        float[] vector = new float[vectorNode.size()];
        for (int i = 0; i < vectorNode.size(); i++) {
            vector[i] = (float) vectorNode.get(i).asDouble();
        }
        return vector;
    }

    public static String toVectorLiteral(float[] vector) {
        StringBuilder sb = new StringBuilder(vector.length * 8 + 2);
        sb.append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        sb.append(']');
        return sb.toString();
    }

    private static String stripTrailingSlash(String value) {
        String result = value;
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static String abbreviate(String value, int max) {
        if (value == null) {
            return "";
        }
        String normalized = value.replaceAll("\\s+", " ").trim();
        return normalized.length() <= max ? normalized : normalized.substring(0, max) + "...";
    }

    private record IndexedVector(int index, float[] vector) {
    }

    private record QueryCacheKey(
        String vendor,
        String baseUrl,
        String modelName,
        Integer dimensions,
        String query
    ) {
    }
}
