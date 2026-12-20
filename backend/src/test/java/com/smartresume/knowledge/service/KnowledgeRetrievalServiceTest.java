package com.smartresume.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.smartresume.ai.dto.EmbeddingSettings;
import com.smartresume.knowledge.config.KnowledgeProperties;
import com.smartresume.knowledge.domain.KnowledgeBaseEntity;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeSearchHit;
import com.smartresume.knowledge.embedding.EmbeddingGateway;
import com.smartresume.knowledge.embedding.EmbeddingResult;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import tools.jackson.databind.json.JsonMapper;

class KnowledgeRetrievalServiceTest {

    private static final long USER_ID = 7L;
    private static final String KB_ID = "kb-1";

    private JdbcTemplate jdbcTemplate;
    private KnowledgeBaseService knowledgeBaseService;
    private EmbeddingGateway embeddingGateway;
    private KnowledgeProperties properties;
    private PlatformTransactionManager transactionManager;
    private KnowledgeRetrievalService service;
    private EmbeddingSettings settings;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        jdbcTemplate = mock(JdbcTemplate.class);
        knowledgeBaseService = mock(KnowledgeBaseService.class);
        embeddingGateway = mock(EmbeddingGateway.class);
        properties = new KnowledgeProperties();
        transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        when(knowledgeBaseService.findByIds(eq(USER_ID), anyList())).thenReturn(List.of(base()));
        when(jdbcTemplate.query(contains("extversion"), any(ResultSetExtractor.class))).thenReturn("0.8.5");
        settings = new EmbeddingSettings("Ollama", "http://localhost:11434", null, "qwen3-embedding:0.6b", 1024);
        float[] queryVector = new float[1024];
        queryVector[0] = 0.1f;
        when(embeddingGateway.getSettings(USER_ID)).thenReturn(settings);
        when(embeddingGateway.embedQuery(eq(settings), anyString())).thenReturn(
            new EmbeddingResult(List.of(queryVector), "qwen3-embedding:0.6b", 1024)
        );
        service = new KnowledgeRetrievalService(
            jdbcTemplate,
            JsonMapper.builder().build(),
            knowledgeBaseService,
            embeddingGateway,
            properties,
            transactionManager
        );
    }

    @Test
    @SuppressWarnings("unchecked")
    void dropsLowSimilarityVectorHitsAndAppliesHnswSettingsInVectorTransaction() {
        when(jdbcTemplate.query(contains("vector_dims"), any(RowMapper.class), any(Object[].class)))
            .thenReturn(List.of(
                candidate(1L, "src/Low.java", "low similarity", 0.05),
                candidate(2L, "src/High.java", "high similarity", 0.62)
            ));
        when(jdbcTemplate.query(contains("ILIKE"), any(RowMapper.class), any(Object[].class)))
            .thenReturn(List.of(candidate(3L, "src/Lexical.java", "lexical hit", 0.4)));

        List<KnowledgeSearchHit> hits = service.search(USER_ID, List.of(KB_ID), "cache design", 6);

        assertThat(hits).extracting(KnowledgeSearchHit::title)
            .containsExactly("src/High.java", "src/Lexical.java");
        verify(jdbcTemplate).execute("SET LOCAL hnsw.ef_search = 80");
        verify(jdbcTemplate).execute("SET LOCAL hnsw.iterative_scan = relaxed_order");
        verify(embeddingGateway).embedQuery(settings, "cache design");
    }

    @Test
    @SuppressWarnings("unchecked")
    void vectorHitsBelowFloorFallBackToFullWeightLexicalOnly() {
        when(jdbcTemplate.query(contains("vector_dims"), any(RowMapper.class), any(Object[].class)))
            .thenReturn(List.of(candidate(1L, "src/Low.java", "low similarity", 0.05)));
        when(jdbcTemplate.query(contains("ILIKE"), any(RowMapper.class), any(Object[].class)))
            .thenReturn(List.of(
                candidate(3L, "src/First.java", "first lexical", 0.4),
                candidate(4L, "src/Second.java", "second lexical", 0.3)
            ));

        List<KnowledgeSearchHit> hits = service.search(USER_ID, List.of(KB_ID), "cache design", 6);

        assertThat(hits).extracting(KnowledgeSearchHit::title)
            .containsExactly("src/First.java", "src/Second.java");
        assertThat(hits.get(0).score()).isCloseTo(1.0 / 61, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(hits.get(1).score()).isCloseTo(1.0 / 62, org.assertj.core.data.Offset.offset(1e-9));
    }

    private KnowledgeBaseEntity base() {
        KnowledgeBaseEntity entity = new KnowledgeBaseEntity();
        entity.setId(KB_ID);
        entity.setName("kb");
        entity.setType("CODE");
        entity.setStatus("READY");
        return entity;
    }

    private HybridHitRanker.Candidate candidate(long id, String path, String content, double similarity) {
        return new HybridHitRanker.Candidate(
            id,
            KB_ID,
            "CODE",
            path,
            content,
            "{\"path\":\"" + path + "\",\"symbol\":\"" + path + "\"}",
            similarity
        );
    }
}
