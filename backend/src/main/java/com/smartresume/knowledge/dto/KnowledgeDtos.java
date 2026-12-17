package com.smartresume.knowledge.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class KnowledgeDtos {

    private KnowledgeDtos() {
    }

    public record KnowledgeStats(
        long documentCount,
        long fileCount,
        long totalBytes,
        long chunkCount,
        long embeddedChunkCount,
        Map<String, Long> languages
    ) {
        public static KnowledgeStats empty() {
            return new KnowledgeStats(0, 0, 0, 0, 0, Map.of());
        }
    }

    public record KnowledgeJobResponse(
        String id,
        String kbId,
        String jobType,
        String status,
        int progress,
        int processedFiles,
        int totalFiles,
        String message,
        LocalDateTime createdAt,
        LocalDateTime startedAt,
        LocalDateTime finishedAt
    ) {
    }

    public record KnowledgeFileResponse(
        String path,
        String language,
        long sizeBytes,
        int lineCount,
        boolean indexed
    ) {
    }

    public record KnowledgeDocumentResponse(
        String id,
        String filename,
        String status,
        String errorMessage
    ) {
    }

    public record KnowledgeBaseResponse(
        String id,
        String name,
        String description,
        String type,
        String status,
        String indexMode,
        String embeddingModel,
        Integer embeddingDim,
        KnowledgeStats stats,
        String errorMessage,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        KnowledgeJobResponse latestJob,
        List<KnowledgeFileResponse> files,
        List<KnowledgeDocumentResponse> documents
    ) {
    }

    public record KnowledgeBaseCreateRequest(
        @NotBlank(message = "{validation.knowledge.nameRequired}")
        @Size(max = 120, message = "{validation.knowledge.nameTooLong}")
        String name,
        @NotBlank(message = "{validation.knowledge.typeRequired}")
        String type,
        @Size(max = 1000, message = "{validation.knowledge.descriptionTooLong}")
        String description
    ) {
    }

    public record KnowledgeUploadResponse(String jobId) {
    }

    public record KnowledgeFileContentResponse(
        String path,
        String language,
        String content,
        boolean truncated,
        long sizeBytes
    ) {
    }

    public record KnowledgeDocumentContentResponse(
        String id,
        String filename,
        String status,
        String errorMessage,
        String content
    ) {
    }

    public record KnowledgeSearchRequest(
        List<String> knowledgeBaseIds,
        @NotBlank(message = "{validation.knowledge.queryRequired}")
        String query,
        Integer topK
    ) {
    }

    public record KnowledgeSearchHit(
        String kbId,
        String kbName,
        String sourceType,
        String title,
        String path,
        Integer startLine,
        Integer endLine,
        String headingPath,
        String content,
        double score
    ) {
    }

    public record KnowledgeSearchResponse(List<KnowledgeSearchHit> hits) {
    }

    public record KnowledgeSource(
        int index,
        String kbId,
        String kbName,
        String sourceType,
        String title,
        String location,
        String content
    ) {
    }

    public record KnowledgeSourcesPayload(boolean used, List<KnowledgeSource> sources) {
    }
}
