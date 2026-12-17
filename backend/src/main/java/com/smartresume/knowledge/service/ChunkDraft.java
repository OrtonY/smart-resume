package com.smartresume.knowledge.service;

import java.util.Map;

public record ChunkDraft(
    String sourceType,
    String sourceRef,
    int chunkIndex,
    String content,
    int tokenCount,
    String lexicalText,
    Map<String, Object> metadata
) {
}
