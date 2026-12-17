package com.smartresume.ai.service;

import com.smartresume.ai.domain.AiConfigurationEntity;
import com.smartresume.ai.dto.AiDtos.AiConfigurationRequest;
import com.smartresume.ai.dto.AiDtos.AiConfigurationResponse;
import com.smartresume.ai.dto.AiDtos.EmbeddingConfigurationRequest;
import com.smartresume.ai.dto.EmbeddingSettings;
import com.smartresume.ai.mapper.AiConfigurationMapper;
import com.smartresume.ai.provider.ChatModelProviderRegistry;
import com.smartresume.ai.provider.VendorMetadata;
import com.smartresume.common.exception.AppException;
import com.smartresume.common.security.CurrentUserContext;
import java.time.LocalDateTime;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AiConfigurationService {

    private static final String EMBEDDING_VENDOR_OLLAMA = "Ollama";
    private static final String EMBEDDING_VENDOR_OPENAI = "OpenAI";
    private static final String OLLAMA_DEFAULT_BASE_URL = "http://localhost:11434";
    private static final String OPENAI_DEFAULT_BASE_URL = "https://api.openai.com";

    private final AiConfigurationMapper aiConfigurationMapper;
    private final ChatModelProviderRegistry chatModelProviderRegistry;

    public AiConfigurationService(
        AiConfigurationMapper aiConfigurationMapper,
        ChatModelProviderRegistry chatModelProviderRegistry
    ) {
        this.aiConfigurationMapper = aiConfigurationMapper;
        this.chatModelProviderRegistry = chatModelProviderRegistry;
    }

    public AiConfigurationResponse getConfiguration() {
        return getConfiguration(CurrentUserContext.requireUserId());
    }

    /**
     * Explicit-user variant used by background knowledge jobs, where no request-scoped
     * {@link CurrentUserContext} exists.
     */
    public AiConfigurationResponse getConfiguration(long userId) {
        AiConfigurationEntity configuration = aiConfigurationMapper.selectOneById(userId);
        return toResponse(configuration);
    }

    public EmbeddingSettings getEmbeddingSettings(long userId) {
        AiConfigurationEntity configuration = aiConfigurationMapper.selectOneById(userId);
        if (configuration == null
            || configuration.getEmbeddingVendor() == null
            || configuration.getEmbeddingVendor().isBlank()
            || configuration.getEmbeddingModel() == null
            || configuration.getEmbeddingModel().isBlank()) {
            return new EmbeddingSettings(null, null, null, null, null);
        }
        return new EmbeddingSettings(
            configuration.getEmbeddingVendor(),
            configuration.getEmbeddingBaseUrl(),
            configuration.getEmbeddingApiKey(),
            configuration.getEmbeddingModel(),
            configuration.getEmbeddingDimensions()
        );
    }

    public AiConfigurationEntity requireConfiguration() {
        AiConfigurationEntity configuration = aiConfigurationMapper.selectOneById(CurrentUserContext.requireUserId());
        if (configuration == null
            || configuration.getVendor() == null
            || configuration.getVendor().isBlank()) {
            throw AppException.of(HttpStatus.PRECONDITION_REQUIRED, "error.ai.notConfigured");
        }
        return configuration;
    }

    @Transactional
    public AiConfigurationResponse saveConfiguration(AiConfigurationRequest request) {
        long userId = CurrentUserContext.requireUserId();
        AiConfigurationEntity configuration = aiConfigurationMapper.selectOneById(userId);
        LocalDateTime now = LocalDateTime.now();
        boolean exists = configuration != null;
        if (!exists) {
            configuration = new AiConfigurationEntity();
            configuration.setId(userId);
            configuration.setUserId(userId);
            configuration.setCreatedAt(now);
        }

        String vendor = request.vendor().trim();
        String apiKey = request.apiKey() == null ? "" : request.apiKey().trim();
        String baseUrl = request.baseUrl() == null ? "" : request.baseUrl().trim();
        String modelName = request.modelName() == null ? "" : request.modelName().trim();

        // Apply provider defaults for empty fields
        VendorMetadata metadata = chatModelProviderRegistry.findProvider(vendor)
            .map(p -> p.getMetadata())
            .orElse(null);

        if (baseUrl.isBlank() && metadata != null) {
            baseUrl = metadata.defaultBaseUrl();
        }

        if (apiKey.isBlank() && isApiKeyRequired(vendor, metadata) && !hasExistingApiKey(configuration)) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.ai.apiKeyRequired");
        }

        configuration.setVendor(vendor);
        configuration.setBaseUrl(baseUrl);
        if (!apiKey.isBlank() || !isApiKeyRequired(vendor, metadata)) {
            configuration.setApiKey(apiKey);
        }
        configuration.setModelName(modelName);
        configuration.setUserId(userId);
        configuration.setUpdatedAt(now);

        if (exists) {
            aiConfigurationMapper.update(configuration);
        } else {
            aiConfigurationMapper.insert(configuration);
        }
        return toResponse(configuration);
    }

    @Transactional
    public AiConfigurationResponse saveEmbeddingConfiguration(EmbeddingConfigurationRequest request) {
        long userId = CurrentUserContext.requireUserId();
        AiConfigurationEntity configuration = aiConfigurationMapper.selectOneById(userId);
        LocalDateTime now = LocalDateTime.now();
        boolean exists = configuration != null;
        if (!exists) {
            configuration = new AiConfigurationEntity();
            configuration.setId(userId);
            configuration.setUserId(userId);
            configuration.setVendor("");
            configuration.setBaseUrl("");
            configuration.setApiKey("");
            configuration.setModelName("");
            configuration.setCreatedAt(now);
        }

        String vendorRaw = request.vendor() == null ? "" : request.vendor().trim();
        String modelName = request.modelName() == null ? "" : request.modelName().trim();

        // A blank model name is the explicit "disable embedding" operation.
        if (modelName.isBlank()) {
            configuration.setEmbeddingVendor(null);
            configuration.setEmbeddingBaseUrl(null);
            configuration.setEmbeddingApiKey(null);
            configuration.setEmbeddingModel(null);
            configuration.setEmbeddingDimensions(null);
            configuration.setUpdatedAt(now);
            if (exists) {
                aiConfigurationMapper.update(configuration);
            } else {
                aiConfigurationMapper.insert(configuration);
            }
            return toResponse(configuration);
        }

        String vendor = normalizeEmbeddingVendor(vendorRaw);
        String baseUrl = request.baseUrl() == null ? "" : request.baseUrl().trim();
        if (baseUrl.isBlank()) {
            baseUrl = EMBEDDING_VENDOR_OLLAMA.equals(vendor)
                ? OLLAMA_DEFAULT_BASE_URL
                : OPENAI_DEFAULT_BASE_URL;
        }
        String apiKey = request.apiKey() == null ? "" : request.apiKey().trim();
        if (apiKey.isBlank() && configuration.getEmbeddingApiKey() != null) {
            apiKey = configuration.getEmbeddingApiKey();
        }
        if (EMBEDDING_VENDOR_OPENAI.equals(vendor) && apiKey.isBlank()) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.ai.embeddingApiKeyRequired");
        }
        Integer dimensions = request.dimensions();
        if (dimensions != null && (dimensions <= 0 || dimensions > 16000)) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.ai.embeddingDimensionsInvalid");
        }

        configuration.setEmbeddingVendor(vendor);
        configuration.setEmbeddingBaseUrl(baseUrl);
        configuration.setEmbeddingApiKey(apiKey);
        configuration.setEmbeddingModel(modelName);
        configuration.setEmbeddingDimensions(dimensions);
        configuration.setUpdatedAt(now);

        if (exists) {
            aiConfigurationMapper.update(configuration);
        } else {
            aiConfigurationMapper.insert(configuration);
        }
        return toResponse(configuration);
    }

    private String normalizeEmbeddingVendor(String vendorRaw) {
        String normalized = vendorRaw.toLowerCase(Locale.ROOT);
        if ("ollama".equals(normalized)) {
            return EMBEDDING_VENDOR_OLLAMA;
        }
        if ("openai".equals(normalized)) {
            return EMBEDDING_VENDOR_OPENAI;
        }
        throw AppException.of(HttpStatus.BAD_REQUEST, "error.ai.embeddingVendorInvalid", vendorRaw);
    }

    private boolean isApiKeyRequired(String vendor, VendorMetadata metadata) {
        if (metadata != null) {
            return metadata.apiKeyRequired();
        }
        // Fallback: Ollama doesn't need API key
        return !"Ollama".equalsIgnoreCase(vendor);
    }

    private boolean hasExistingApiKey(AiConfigurationEntity configuration) {
        return configuration != null
            && configuration.getApiKey() != null
            && !configuration.getApiKey().isBlank();
    }

    private AiConfigurationResponse toResponse(AiConfigurationEntity configuration) {
        if (configuration == null) {
            return new AiConfigurationResponse("", "", "", "", false, null, null, null, null, null, false, false);
        }
        boolean chatConfigured = configuration.getVendor() != null && !configuration.getVendor().isBlank();
        boolean embeddingConfigured = configuration.getEmbeddingVendor() != null
            && !configuration.getEmbeddingVendor().isBlank()
            && configuration.getEmbeddingModel() != null
            && !configuration.getEmbeddingModel().isBlank();
        boolean embeddingKeyConfigured = configuration.getEmbeddingApiKey() != null
            && !configuration.getEmbeddingApiKey().isBlank();
        // Owner decision (2026-12-17): return the current user's stored keys so the settings
        // form is prefilled after reload and can fetch model lists without re-entering secrets.
        // This endpoint is authenticated and scoped to the current user; never log the response.
        return new AiConfigurationResponse(
            chatConfigured && configuration.getVendor() != null ? configuration.getVendor() : "",
            chatConfigured && configuration.getBaseUrl() != null ? configuration.getBaseUrl() : "",
            chatConfigured && configuration.getApiKey() != null ? configuration.getApiKey() : "",
            chatConfigured && configuration.getModelName() != null ? configuration.getModelName() : "",
            chatConfigured,
            embeddingConfigured ? configuration.getEmbeddingVendor() : null,
            embeddingConfigured ? configuration.getEmbeddingBaseUrl() : null,
            embeddingConfigured && configuration.getEmbeddingApiKey() != null
                ? configuration.getEmbeddingApiKey()
                : "",
            embeddingConfigured ? configuration.getEmbeddingModel() : null,
            embeddingConfigured ? configuration.getEmbeddingDimensions() : null,
            embeddingKeyConfigured,
            embeddingConfigured
        );
    }
}
