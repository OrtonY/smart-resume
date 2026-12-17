package com.smartresume.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.smartresume.ai.domain.AiConfigurationEntity;
import com.smartresume.ai.dto.AiDtos.AiConfigurationResponse;
import com.smartresume.ai.dto.AiDtos.EmbeddingConfigurationRequest;
import com.smartresume.ai.mapper.AiConfigurationMapper;
import com.smartresume.ai.provider.ChatModelProviderRegistry;
import com.smartresume.common.exception.AppException;
import com.smartresume.common.security.CurrentUserContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AiConfigurationEmbeddingTest {

    private AiConfigurationMapper mapper;
    private AiConfigurationService service;

    @BeforeEach
    void setUp() {
        mapper = mock(AiConfigurationMapper.class);
        service = new AiConfigurationService(mapper, mock(ChatModelProviderRegistry.class));
        CurrentUserContext.set(new CurrentUserContext.AuthenticatedUser(7L, "tester", false));
    }

    @AfterEach
    void tearDown() {
        CurrentUserContext.clear();
    }

    @Test
    void savingEmbeddingCreatesConfigRowAndNormalizesVendorDefaults() {
        when(mapper.selectOneById(7L)).thenReturn(null);

        AiConfigurationResponse response = service.saveEmbeddingConfiguration(
            new EmbeddingConfigurationRequest("ollama", "", "", "qwen3-embedding:0.6b", 1024)
        );

        ArgumentCaptor<AiConfigurationEntity> captor = ArgumentCaptor.forClass(AiConfigurationEntity.class);
        verify(mapper).insert(captor.capture());
        AiConfigurationEntity saved = captor.getValue();
        assertThat(saved.getVendor()).isEmpty();
        assertThat(saved.getEmbeddingVendor()).isEqualTo("Ollama");
        assertThat(saved.getEmbeddingBaseUrl()).isEqualTo("http://localhost:11434");
        assertThat(saved.getEmbeddingModel()).isEqualTo("qwen3-embedding:0.6b");
        assertThat(saved.getEmbeddingDimensions()).isEqualTo(1024);
        assertThat(saved.getEmbeddingApiKey()).isEmpty();
        assertThat(response.embeddingConfigured()).isTrue();
        assertThat(response.embeddingVendor()).isEqualTo("Ollama");
        assertThat(response.embeddingModelName()).isEqualTo("qwen3-embedding:0.6b");
        assertThat(response.configured()).isFalse();
    }

    @Test
    void getConfigurationReturnsBothConfigsIncludingApiKeysForFormPrefill() {
        AiConfigurationEntity entity = new AiConfigurationEntity();
        entity.setId(7L);
        entity.setUserId(7L);
        entity.setVendor("OpenAI");
        entity.setBaseUrl("https://api.openai.com");
        entity.setModelName("gpt-4o-mini");
        entity.setApiKey("sk-chat");
        entity.setEmbeddingVendor("OpenAI");
        entity.setEmbeddingBaseUrl("https://api.openai.com");
        entity.setEmbeddingApiKey("sk-embed");
        entity.setEmbeddingModel("text-embedding-3-small");
        entity.setEmbeddingDimensions(1536);
        when(mapper.selectOneById(7L)).thenReturn(entity);

        AiConfigurationResponse response = service.getConfiguration();

        assertThat(response.configured()).isTrue();
        assertThat(response.vendor()).isEqualTo("OpenAI");
        assertThat(response.modelName()).isEqualTo("gpt-4o-mini");
        assertThat(response.apiKey()).isEqualTo("sk-chat");
        assertThat(response.embeddingConfigured()).isTrue();
        assertThat(response.embeddingApiKeyConfigured()).isTrue();
        assertThat(response.embeddingApiKey()).isEqualTo("sk-embed");
        assertThat(response.embeddingDimensions()).isEqualTo(1536);
        assertThat(response.toString()).contains("sk-chat").contains("sk-embed");
    }

    @Test
    void getConfigurationWithoutRowReturnsEmptyKeys() {
        when(mapper.selectOneById(7L)).thenReturn(null);

        AiConfigurationResponse response = service.getConfiguration();

        assertThat(response.configured()).isFalse();
        assertThat(response.apiKey()).isEmpty();
        assertThat(response.embeddingApiKey()).isNullOrEmpty();
        assertThat(response.embeddingConfigured()).isFalse();
    }

    @Test
    void blankModelNameClearsEmbeddingConfiguration() {
        AiConfigurationEntity entity = existingWithEmbedding();
        when(mapper.selectOneById(7L)).thenReturn(entity);

        AiConfigurationResponse response = service.saveEmbeddingConfiguration(
            new EmbeddingConfigurationRequest("Ollama", "", "", "  ", null)
        );

        verify(mapper).update(entity);
        assertThat(entity.getEmbeddingVendor()).isNull();
        assertThat(entity.getEmbeddingModel()).isNull();
        assertThat(entity.getEmbeddingBaseUrl()).isNull();
        assertThat(entity.getEmbeddingApiKey()).isNull();
        assertThat(entity.getEmbeddingDimensions()).isNull();
        assertThat(response.embeddingConfigured()).isFalse();
        assertThat(service.getEmbeddingSettings(7L).configured()).isFalse();
    }

    @Test
    void blankApiKeyKeepsPreviouslyStoredKey() {
        AiConfigurationEntity entity = existingWithEmbedding();
        entity.setEmbeddingVendor("OpenAI");
        entity.setEmbeddingApiKey("sk-old");
        when(mapper.selectOneById(7L)).thenReturn(entity);

        service.saveEmbeddingConfiguration(
            new EmbeddingConfigurationRequest("OpenAI", "https://api.openai.com", "", "text-embedding-3-large", null)
        );

        assertThat(entity.getEmbeddingApiKey()).isEqualTo("sk-old");
        assertThat(entity.getEmbeddingModel()).isEqualTo("text-embedding-3-large");
        assertThat(entity.getEmbeddingDimensions()).isNull();
        verify(mapper).update(entity);
    }

    @Test
    void openAiRequiresApiKeyAndUnknownVendorIsRejected() {
        when(mapper.selectOneById(7L)).thenReturn(null);

        assertThatThrownBy(() -> service.saveEmbeddingConfiguration(
            new EmbeddingConfigurationRequest("OpenAI", "", "", "text-embedding-3-small", null)
        )).isInstanceOfSatisfying(AppException.class,
            e -> assertThat(e.getMessageKey()).isEqualTo("error.ai.embeddingApiKeyRequired"));

        assertThatThrownBy(() -> service.saveEmbeddingConfiguration(
            new EmbeddingConfigurationRequest("Anthropic", "", "", "claude-embed", null)
        )).isInstanceOfSatisfying(AppException.class,
            e -> assertThat(e.getMessageKey()).isEqualTo("error.ai.embeddingVendorInvalid"));
        verify(mapper, never()).insert(org.mockito.ArgumentMatchers.any(AiConfigurationEntity.class));
    }

    private AiConfigurationEntity existingWithEmbedding() {
        AiConfigurationEntity entity = new AiConfigurationEntity();
        entity.setId(7L);
        entity.setUserId(7L);
        entity.setVendor("OpenAI");
        entity.setBaseUrl("https://api.openai.com");
        entity.setModelName("gpt-4o-mini");
        entity.setApiKey("sk-chat");
        entity.setEmbeddingVendor("Ollama");
        entity.setEmbeddingBaseUrl("http://192.168.5.36:11434");
        entity.setEmbeddingModel("qwen3-embedding:0.6b");
        entity.setEmbeddingApiKey("");
        entity.setEmbeddingDimensions(1024);
        return entity;
    }
}
