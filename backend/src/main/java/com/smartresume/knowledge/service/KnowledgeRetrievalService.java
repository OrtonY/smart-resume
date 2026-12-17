package com.smartresume.knowledge.service;

import com.smartresume.ai.dto.EmbeddingSettings;
import com.smartresume.knowledge.domain.KnowledgeBaseEntity;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeSearchHit;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeSearchRequest;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeSearchResponse;
import com.smartresume.knowledge.embedding.EmbeddingGateway;
import com.smartresume.knowledge.embedding.EmbeddingResult;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
public class KnowledgeRetrievalService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeRetrievalService.class);
    private static final int DEFAULT_TOP_K = 6;
    private static final int MAX_TOP_K = 20;
    private static final int RRF_K = 60;
    private static final double LEXICAL_WEIGHT = 0.8;
    private static final Pattern QUERY_SPLIT = Pattern.compile("[\\s,，。.;；:：/\\\\|()（）\\[\\]{}<>?？!！\"“”'‘’、]+");
    private static final Pattern CJK = Pattern.compile("[\\u4e00-\\u9fff]");

    private final JdbcTemplate jdbcTemplate;
    private final JsonMapper jsonMapper;
    private final KnowledgeBaseService knowledgeBaseService;
    private final EmbeddingGateway embeddingGateway;

    public KnowledgeRetrievalService(
        JdbcTemplate jdbcTemplate,
        JsonMapper jsonMapper,
        KnowledgeBaseService knowledgeBaseService,
        EmbeddingGateway embeddingGateway
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.jsonMapper = jsonMapper;
        this.knowledgeBaseService = knowledgeBaseService;
        this.embeddingGateway = embeddingGateway;
    }

    public KnowledgeSearchResponse searchForCurrentUser(KnowledgeSearchRequest request) {
        long userId = com.smartresume.common.security.CurrentUserContext.requireUserId();
        int topK = request.topK() == null ? DEFAULT_TOP_K : Math.max(1, Math.min(MAX_TOP_K, request.topK()));
        return new KnowledgeSearchResponse(search(userId, request.knowledgeBaseIds(), request.query(), topK));
    }

    public List<KnowledgeSearchHit> search(long userId, List<String> kbIds, String query, int topK) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        int limit = Math.max(1, Math.min(MAX_TOP_K, topK <= 0 ? DEFAULT_TOP_K : topK));
        List<KnowledgeBaseEntity> bases;
        if (kbIds == null || kbIds.isEmpty()) {
            bases = knowledgeBaseService.listOwnedByType(userId, null).stream()
                .filter(kb -> "READY".equals(kb.getStatus()) || "PARTIAL".equals(kb.getStatus()))
                .toList();
        } else {
            bases = knowledgeBaseService.findByIds(userId, kbIds);
        }
        if (bases.isEmpty()) {
            return List.of();
        }
        Map<String, String> kbNames = new LinkedHashMap<>();
        for (KnowledgeBaseEntity base : bases) {
            kbNames.put(base.getId(), base.getName());
        }
        List<String> ids = new ArrayList<>(kbNames.keySet());
        String normalizedQuery = query.strip();
        int candidateLimit = Math.min(60, Math.max(limit * 4, 16));

        LinkedHashMap<Long, ScoredChunk> merged = new LinkedHashMap<>();
        boolean vectorAttempted = false;
        EmbeddingSettings settings = embeddingGateway.getSettings(userId);
        if (settings != null && settings.configured()) {
            try {
                EmbeddingResult queryEmbedding = embeddingGateway.embed(settings, List.of(normalizedQuery));
                String vectorLiteral = EmbeddingGateway.toVectorLiteral(queryEmbedding.vectors().get(0));
                List<ScoredChunk> vectorRows = vectorSearch(userId, ids, vectorLiteral, settings.modelName(), candidateLimit);
                vectorAttempted = !vectorRows.isEmpty();
                for (int i = 0; i < vectorRows.size(); i++) {
                    ScoredChunk row = vectorRows.get(i);
                    merge(merged, row, 1.0 / (RRF_K + i + 1));
                }
            } catch (Exception e) {
                log.warn("Vector search fallback to lexical only (userId={}): {}", userId, e.getMessage());
            }
        }

        List<ScoredChunk> lexicalRows = lexicalSearch(userId, ids, normalizedQuery, candidateLimit);
        for (int i = 0; i < lexicalRows.size(); i++) {
            ScoredChunk row = lexicalRows.get(i);
            double weight = vectorAttempted ? LEXICAL_WEIGHT : 1.0;
            merge(merged, row, weight / (RRF_K + i + 1));
        }

        return merged.values().stream()
            .sorted(Comparator.comparingDouble(ScoredChunk::rrfScore).reversed()
                .thenComparingLong(ScoredChunk::id))
            .limit(limit)
            .map(chunk -> toHit(chunk, kbNames.get(chunk.kbId())))
            .toList();
    }

    private void merge(Map<Long, ScoredChunk> merged, ScoredChunk row, double contribution) {
        ScoredChunk existing = merged.get(row.id());
        if (existing == null) {
            merged.put(row.id(), row.withScore(contribution));
        } else {
            merged.put(row.id(), existing.withScore(existing.rrfScore() + contribution));
        }
    }

    private List<ScoredChunk> vectorSearch(
        long userId,
        List<String> kbIds,
        String vectorLiteral,
        String embeddingModel,
        int candidateLimit
    ) {
        String placeholders = String.join(",", Collections.nCopies(kbIds.size(), "?"));
        String sql = "SELECT c.id, c.kb_id, c.source_type, c.source_ref, c.content, c.metadata_json, "
            + "1 - (c.embedding <=> ?::vector) AS score "
            + "FROM knowledge_chunks c WHERE c.user_id = ? AND c.kb_id IN (" + placeholders + ") "
            + "AND c.embedding IS NOT NULL AND c.embedding_model = ? "
            + "ORDER BY c.embedding <=> ?::vector LIMIT ?";
        List<Object> args = new ArrayList<>();
        args.add(vectorLiteral);
        args.add(userId);
        args.addAll(kbIds);
        args.add(embeddingModel);
        args.add(vectorLiteral);
        args.add(candidateLimit);
        return jdbcTemplate.query(sql, (rs, rowNum) -> new ScoredChunk(
            rs.getLong("id"),
            rs.getString("kb_id"),
            rs.getString("source_type"),
            rs.getString("source_ref"),
            rs.getString("content"),
            rs.getString("metadata_json"),
            rs.getDouble("score")
        ), args.toArray());
    }

    private List<ScoredChunk> lexicalSearch(long userId, List<String> kbIds, String query, int candidateLimit) {
        List<String> terms = buildTerms(query);
        if (terms.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(",", Collections.nCopies(kbIds.size(), "?"));
        StringBuilder termCondition = new StringBuilder();
        for (int i = 0; i < terms.size(); i++) {
            if (i > 0) {
                termCondition.append(" OR ");
            }
            termCondition.append("c.lexical_text ILIKE ?");
        }
        String sql = "SELECT c.id, c.kb_id, c.source_type, c.source_ref, c.content, c.metadata_json, "
            + "GREATEST(similarity(c.lexical_text, ?), word_similarity(?, c.lexical_text)) AS score "
            + "FROM knowledge_chunks c WHERE c.user_id = ? AND c.kb_id IN (" + placeholders + ") "
            + "AND (" + termCondition + ") ORDER BY score DESC, c.id LIMIT ?";
        List<Object> args = new ArrayList<>();
        args.add(query);
        args.add(query);
        args.add(userId);
        args.addAll(kbIds);
        for (String term : terms) {
            args.add("%" + escapeLike(term) + "%");
        }
        args.add(candidateLimit);
        return jdbcTemplate.query(sql, (rs, rowNum) -> new ScoredChunk(
            rs.getLong("id"),
            rs.getString("kb_id"),
            rs.getString("source_type"),
            rs.getString("source_ref"),
            rs.getString("content"),
            rs.getString("metadata_json"),
            rs.getDouble("score")
        ), args.toArray());
    }

    private List<String> buildTerms(String query) {
        String lower = query.toLowerCase(Locale.ROOT);
        Set<String> terms = new LinkedHashSet<>();
        for (String rawToken : QUERY_SPLIT.split(lower)) {
            String token = rawToken.strip();
            if (token.isEmpty() || token.length() > 80) {
                continue;
            }
            if (token.length() >= 2) {
                terms.add(token);
            }
            if (CJK.matcher(token).find() && token.length() > 2) {
                for (int i = 0; i + 1 < token.length() && terms.size() < 14; i++) {
                    terms.add(token.substring(i, i + 2));
                }
            }
            if (terms.size() >= 14) {
                break;
            }
        }
        return terms.stream().filter(t -> t.length() >= 2).limit(14).toList();
    }

    private String escapeLike(String term) {
        return term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private KnowledgeSearchHit toHit(ScoredChunk chunk, String kbName) {
        JsonNode metadata = null;
        if (chunk.metadataJson() != null && !chunk.metadataJson().isBlank()) {
            try {
                metadata = jsonMapper.readTree(chunk.metadataJson());
            } catch (RuntimeException ignored) {
                metadata = null;
            }
        }
        String path = text(metadata, "path");
        String headingPath = text(metadata, "headingPath");
        Integer startLine = integer(metadata, "startLine");
        Integer endLine = integer(metadata, "endLine");
        String symbol = text(metadata, "symbol");
        String filename = text(metadata, "filename");
        if ("DOCUMENT".equals(chunk.sourceType())) {
            if (path == null) {
                path = filename == null ? chunk.sourceRef() : filename;
            }
        } else if (path == null) {
            path = chunk.sourceRef();
        }
        String title;
        if ("CODE".equals(chunk.sourceType())) {
            title = symbol != null && !symbol.isBlank() ? symbol : path;
        } else {
            title = filename != null && !filename.isBlank() ? filename : (path == null ? "document" : path);
            path = filename != null && !filename.isBlank() ? filename : path;
        }
        return new KnowledgeSearchHit(
            chunk.kbId(),
            kbName == null ? "" : kbName,
            chunk.sourceType(),
            title,
            path,
            startLine,
            endLine,
            headingPath,
            chunk.content(),
            chunk.rrfScore()
        );
    }

    private String text(JsonNode metadata, String field) {
        if (metadata == null) {
            return null;
        }
        JsonNode value = metadata.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        return value.asString();
    }

    private Integer integer(JsonNode metadata, String field) {
        if (metadata == null) {
            return null;
        }
        JsonNode value = metadata.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        try {
            return value.asInt();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private record ScoredChunk(
        long id,
        String kbId,
        String sourceType,
        String sourceRef,
        String content,
        String metadataJson,
        double rrfScore
    ) {
        ScoredChunk withScore(double score) {
            return new ScoredChunk(id, kbId, sourceType, sourceRef, content, metadataJson, score);
        }
    }
}
