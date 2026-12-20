package com.smartresume.knowledge.service;

import com.smartresume.ai.dto.EmbeddingSettings;
import com.smartresume.knowledge.config.KnowledgeProperties;
import com.smartresume.knowledge.domain.KnowledgeBaseEntity;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeSearchHit;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeSearchRequest;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeSearchResponse;
import com.smartresume.knowledge.embedding.EmbeddingGateway;
import com.smartresume.knowledge.embedding.EmbeddingResult;
import com.smartresume.knowledge.service.HybridHitRanker.Candidate;
import com.smartresume.knowledge.service.HybridHitRanker.Ranked;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
public class KnowledgeRetrievalService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeRetrievalService.class);
    private static final int DEFAULT_TOP_K = 6;
    private static final int MAX_TOP_K = 20;
    private static final int MIN_EF_SEARCH = 40;
    private static final int MAX_EF_SEARCH = 1000;
    private static final double EXACT_PHRASE_BOOST = 0.25;
    private static final Pattern QUERY_SPLIT = Pattern.compile("[\\s,，。.;；:：/\\\\|()（）\\[\\]{}<>?？!！\"“”'‘’、]+");
    private static final Pattern CJK = Pattern.compile("[\\u4e00-\\u9fff]");

    private final JdbcTemplate jdbcTemplate;
    private final JsonMapper jsonMapper;
    private final KnowledgeBaseService knowledgeBaseService;
    private final EmbeddingGateway embeddingGateway;
    private final KnowledgeProperties properties;
    private final HybridHitRanker hybridRanker;
    private final TransactionTemplate vectorTransaction;
    private volatile HnswSettingsSupport hnswSettingsSupport;

    public KnowledgeRetrievalService(
        JdbcTemplate jdbcTemplate,
        JsonMapper jsonMapper,
        KnowledgeBaseService knowledgeBaseService,
        EmbeddingGateway embeddingGateway,
        KnowledgeProperties properties,
        PlatformTransactionManager transactionManager
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.jsonMapper = jsonMapper;
        this.knowledgeBaseService = knowledgeBaseService;
        this.embeddingGateway = embeddingGateway;
        this.properties = properties;
        this.hybridRanker = new HybridHitRanker(
            HybridHitRanker.DEFAULT_RRF_K,
            HybridHitRanker.DEFAULT_LEXICAL_WEIGHT_WITH_VECTOR,
            properties.getMaxHitsPerSource()
        );
        this.vectorTransaction = new TransactionTemplate(transactionManager);
        // SET LOCAL needs a transaction; REQUIRES_NEW keeps a failed vector attempt from
        // aborting the caller's transaction or poisoning the lexical fallback.
        this.vectorTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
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

        List<Candidate> vectorCandidates = List.of();
        EmbeddingSettings settings = embeddingGateway.getSettings(userId);
        if (settings != null && settings.configured()) {
            try {
                EmbeddingResult queryEmbedding = embeddingGateway.embedQuery(settings, normalizedQuery);
                List<float[]> vectors = queryEmbedding.vectors();
                if (!vectors.isEmpty()) {
                    String vectorLiteral = EmbeddingGateway.toVectorLiteral(vectors.get(0));
                    List<Candidate> rawVectorRows = vectorSearch(
                        userId, ids, vectorLiteral, settings.modelName(), queryEmbedding.dimensions(), candidateLimit
                    );
                    double minSimilarity = properties.getMinVectorSimilarity();
                    vectorCandidates = rawVectorRows.stream()
                        .filter(row -> Double.isFinite(row.similarity()) && row.similarity() >= minSimilarity)
                        .toList();
                }
            } catch (Exception e) {
                log.warn("Vector search fallback to lexical only (userId={}): {}", userId, e.getMessage());
                vectorCandidates = List.of();
            }
        }

        List<Candidate> lexicalCandidates = lexicalSearch(userId, ids, normalizedQuery, candidateLimit);
        List<Ranked> ranked = hybridRanker.rank(vectorCandidates, lexicalCandidates, limit);
        return ranked.stream()
            .map(hit -> toHit(hit.candidate(), hit.score(), kbNames.get(hit.candidate().kbId())))
            .toList();
    }

    /**
     * Builds the vector query. For dimensions covered by the V32 partial HNSW indexes the
     * column expression must match the index expression exactly and repeat the vector_dims
     * predicate, otherwise PostgreSQL cannot prove the partial index applies.
     */
    static String buildVectorSearchSql(int kbCount, int dimensions) {
        String placeholders = String.join(",", Collections.nCopies(Math.max(1, kbCount), "?"));
        String castType = vectorIndexCastType(dimensions);
        String columnExpression = castType == null ? "c.embedding" : "c.embedding::" + castType;
        String parameterCast = castType == null ? "?::vector" : "?::" + castType;
        String dimensionPredicate = castType == null ? "" : " AND vector_dims(c.embedding) = " + dimensions;
        return "SELECT c.id, c.kb_id, c.source_type, c.source_ref, c.content, c.metadata_json, "
            + "1 - (" + columnExpression + " <=> " + parameterCast + ") AS score "
            + "FROM knowledge_chunks c WHERE c.user_id = ? AND c.kb_id IN (" + placeholders + ") "
            + "AND c.embedding IS NOT NULL AND c.embedding_model = ?" + dimensionPredicate + " "
            + "ORDER BY " + columnExpression + " <=> " + parameterCast + " LIMIT ?";
    }

    static String vectorIndexCastType(int dimensions) {
        return switch (dimensions) {
            case 384, 768, 1024, 1536 -> "vector(" + dimensions + ")";
            case 3072 -> "halfvec(3072)";
            default -> null;
        };
    }

    private List<Candidate> vectorSearch(
        long userId,
        List<String> kbIds,
        String vectorLiteral,
        String embeddingModel,
        int dimensions,
        int candidateLimit
    ) {
        String sql = buildVectorSearchSql(kbIds.size(), dimensions);
        List<Object> args = new ArrayList<>();
        args.add(vectorLiteral);
        args.add(userId);
        args.addAll(kbIds);
        args.add(embeddingModel);
        args.add(vectorLiteral);
        args.add(candidateLimit);
        List<Candidate> rows = vectorTransaction.execute(status -> {
            applyHnswSettings();
            return jdbcTemplate.query(sql, this::mapCandidate, args.toArray());
        });
        return rows == null ? List.of() : rows;
    }

    private void applyHnswSettings() {
        HnswSettingsSupport support = hnswSettingsSupport();
        if (support.efSearch()) {
            int efSearch = Math.max(MIN_EF_SEARCH, Math.min(MAX_EF_SEARCH, properties.getVectorEfSearch()));
            jdbcTemplate.execute("SET LOCAL hnsw.ef_search = " + efSearch);
        }
        if (support.iterativeScan()) {
            // Filtered ANN scans otherwise stop after ef_search candidates, which starves
            // results when user/kb/model filters keep only a small slice of the table.
            jdbcTemplate.execute("SET LOCAL hnsw.iterative_scan = relaxed_order");
        }
    }

    private HnswSettingsSupport hnswSettingsSupport() {
        HnswSettingsSupport cached = hnswSettingsSupport;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (hnswSettingsSupport == null) {
                hnswSettingsSupport = detectHnswSettingsSupport();
            }
            return hnswSettingsSupport;
        }
    }

    private HnswSettingsSupport detectHnswSettingsSupport() {
        try {
            String version = jdbcTemplate.query(
                "SELECT extversion FROM pg_extension WHERE extname = 'vector'",
                rs -> rs.next() ? rs.getString(1) : null
            );
            int[] parsed = parseMajorMinor(version);
            if (parsed != null) {
                boolean efSearch = parsed[0] > 0 || parsed[1] >= 5;
                boolean iterativeScan = parsed[0] > 0 || parsed[1] >= 8;
                return new HnswSettingsSupport(efSearch, iterativeScan);
            }
        } catch (RuntimeException e) {
            log.debug("Unable to read pgvector extension version: {}", e.getMessage());
        }
        // Fallback for unexpected extension metadata: probe the GUCs directly.
        return new HnswSettingsSupport(
            pgSettingExists("hnsw.ef_search"),
            pgSettingExists("hnsw.iterative_scan")
        );
    }

    private int[] parseMajorMinor(String version) {
        if (version == null || version.isBlank()) {
            return null;
        }
        String[] parts = version.trim().split("\\.");
        if (parts.length < 2) {
            return null;
        }
        try {
            return new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1])};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean pgSettingExists(String name) {
        try {
            String value = jdbcTemplate.query(
                "SELECT current_setting('" + name + "', true)",
                rs -> rs.next() ? rs.getString(1) : null
            );
            return value != null;
        } catch (RuntimeException e) {
            log.debug("PostgreSQL setting {} is not available: {}", name, e.getMessage());
            return false;
        }
    }

    private List<Candidate> lexicalSearch(long userId, List<String> kbIds, String query, int candidateLimit) {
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
            + "(GREATEST(similarity(c.lexical_text, ?), word_similarity(?, c.lexical_text)) "
            + "+ CASE WHEN c.lexical_text ILIKE ? ESCAPE '\\' THEN " + EXACT_PHRASE_BOOST + " ELSE 0 END) AS score "
            + "FROM knowledge_chunks c WHERE c.user_id = ? AND c.kb_id IN (" + placeholders + ") "
            + "AND (" + termCondition + ") ORDER BY score DESC, c.id LIMIT ?";
        List<Object> args = new ArrayList<>();
        args.add(query);
        args.add(query);
        args.add("%" + escapeLike(query) + "%");
        args.add(userId);
        args.addAll(kbIds);
        for (String term : terms) {
            args.add("%" + escapeLike(term) + "%");
        }
        args.add(candidateLimit);
        return jdbcTemplate.query(sql, this::mapCandidate, args.toArray());
    }

    private Candidate mapCandidate(ResultSet rs, int rowNum) throws SQLException {
        return new Candidate(
            rs.getLong("id"),
            rs.getString("kb_id"),
            rs.getString("source_type"),
            rs.getString("source_ref"),
            rs.getString("content"),
            rs.getString("metadata_json"),
            rs.getDouble("score")
        );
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

    private KnowledgeSearchHit toHit(Candidate chunk, double score, String kbName) {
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
            score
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

    private record HnswSettingsSupport(boolean efSearch, boolean iterativeScan) {
    }
}
