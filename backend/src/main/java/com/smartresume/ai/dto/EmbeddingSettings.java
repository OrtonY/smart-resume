package com.smartresume.ai.dto;

/**
 * Internal immutable view of the per-user embedding configuration.
 * The API key is never serialized to clients through this record.
 */
public record EmbeddingSettings(
    String vendor,
    String baseUrl,
    String apiKey,
    String modelName,
    Integer dimensions
) {
    public boolean configured() {
        return vendor != null && !vendor.isBlank() && modelName != null && !modelName.isBlank();
    }
}
