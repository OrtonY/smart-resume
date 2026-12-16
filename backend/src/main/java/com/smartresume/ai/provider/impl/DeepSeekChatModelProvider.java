package com.smartresume.ai.provider.impl;

import com.smartresume.ai.domain.AiConfigurationEntity;
import com.smartresume.ai.provider.ChatModelProvider;
import com.smartresume.ai.provider.VendorMetadata;
import io.micrometer.observation.ObservationRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Provider for DeepSeek models.
 * Uses OpenAI-compatible protocol internally with DeepSeek's default base URL.
 */
@Component
public class DeepSeekChatModelProvider implements ChatModelProvider {

    private static final String VENDOR = "DeepSeek";
    private static final String DEFAULT_BASE_URL = "https://api.deepseek.com";

    @Override
    public boolean supports(String vendor) {
        return VENDOR.equalsIgnoreCase(vendor);
    }

    @Override
    public ChatModel createChatModel(AiConfigurationEntity config) {
        String baseUrl = resolveApiBaseUrl(config.getBaseUrl());
        OpenAiChatOptions options = OpenAiChatOptions.builder()
            .baseUrl(baseUrl)
            .apiKey(config.getApiKey())
            .model(config.getModelName())
            .temperature(0.3)
            .build();
        return OpenAiChatModel.builder()
            .options(options)
            .observationRegistry(ObservationRegistry.NOOP)
            .build();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<String> listModels(String baseUrl, String apiKey) {
        String url = resolveBaseUrl(baseUrl);
        RestClient restClient = RestClient.builder()
            .baseUrl(url)
            .defaultHeader("Authorization", "Bearer " + apiKey)
            .build();
        Map<String, Object> response = restClient.get()
            .uri("/v1/models")
            .retrieve()
            .body(Map.class);
        if (response == null || !response.containsKey("data")) {
            return List.of();
        }
        List<Map<String, Object>> data = (List<Map<String, Object>>) response.get("data");
        List<String> models = new ArrayList<>();
        for (Map<String, Object> model : data) {
            Object id = model.get("id");
            if (id != null) {
                models.add(id.toString());
            }
        }
        models.sort(String::compareTo);
        return models;
    }

    @Override
    public VendorMetadata getMetadata() {
        return new VendorMetadata(
            VENDOR,
            DEFAULT_BASE_URL,
            "https://api.deepseek.com",
            "sk-...",
            "deepseek-chat",
            true,
            List.of()
        );
    }

    private String resolveBaseUrl(String baseUrl) {
        return (baseUrl == null || baseUrl.isBlank()) ? DEFAULT_BASE_URL : baseUrl.trim();
    }

    /**
     * Spring AI 2.x delegates to the OpenAI Java SDK, which appends
     * {@code /chat/completions} directly to the configured base URL. Spring AI 1.x
     * appended {@code /v1/chat/completions} to the configured host, so normalize the
     * base URL to keep existing configurations pointing to the same endpoint.
     */
    private String resolveApiBaseUrl(String baseUrl) {
        String normalized = resolveBaseUrl(baseUrl).replaceAll("/+$", "");
        return normalized.endsWith("/v1") ? normalized : normalized + "/v1";
    }
}
