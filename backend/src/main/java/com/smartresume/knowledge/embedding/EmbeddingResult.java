package com.smartresume.knowledge.embedding;

import java.util.List;

public record EmbeddingResult(List<float[]> vectors, String model, int dimensions) {
}
