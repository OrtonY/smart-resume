package com.smartresume.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.smartresume.ai.dto.EmbeddingSettings;
import com.smartresume.knowledge.config.KnowledgeProperties;
import com.smartresume.knowledge.domain.KnowledgeBaseEntity;
import com.smartresume.knowledge.domain.KnowledgeChunkEntity;
import com.smartresume.knowledge.domain.KnowledgeFileEntity;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeStats;
import com.smartresume.knowledge.embedding.EmbeddingGateway;
import com.smartresume.knowledge.mapper.KnowledgeBaseMapper;
import com.smartresume.knowledge.mapper.KnowledgeChunkMapper;
import com.smartresume.knowledge.mapper.KnowledgeDocumentMapper;
import com.smartresume.knowledge.mapper.KnowledgeFileMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.context.MessageSource;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

class KnowledgeIngestionServiceRepositoryReindexTest {

    private static final long USER_ID = 7L;
    private static final String KB_ID = "kb-code";

    @TempDir
    Path repoRoot;

    private KnowledgeBaseMapper baseMapper;
    private KnowledgeBaseService knowledgeBaseService;
    private KnowledgeFileMapper fileMapper;
    private KnowledgeChunkMapper chunkMapper;
    private KnowledgeJobService jobService;
    private KnowledgeStorage storage;
    private CodeChunker codeChunker;
    private EmbeddingGateway embeddingGateway;
    private JdbcTemplate jdbcTemplate;
    private KnowledgeIngestionService service;

    @BeforeEach
    void setUp() {
        baseMapper = mock(KnowledgeBaseMapper.class);
        knowledgeBaseService = mock(KnowledgeBaseService.class);
        fileMapper = mock(KnowledgeFileMapper.class);
        chunkMapper = mock(KnowledgeChunkMapper.class);
        jobService = mock(KnowledgeJobService.class);
        storage = mock(KnowledgeStorage.class);
        codeChunker = mock(CodeChunker.class);
        embeddingGateway = mock(EmbeddingGateway.class);
        jdbcTemplate = mock(JdbcTemplate.class);

        KnowledgeBaseEntity kb = new KnowledgeBaseEntity();
        kb.setId(KB_ID);
        kb.setUserId(USER_ID);
        kb.setType("CODE");
        kb.setStatus("READY");
        when(baseMapper.selectOneById(KB_ID)).thenReturn(kb);
        when(storage.repositoryRoot(USER_ID, KB_ID)).thenReturn(repoRoot);
        when(knowledgeBaseService.computeStats(KB_ID, "CODE")).thenReturn(KnowledgeStats.empty());
        when(embeddingGateway.getSettings(USER_ID)).thenReturn(null);
        when(codeChunker.chunk(anyString(), anyString(), anyString())).thenAnswer(invocation -> {
            String path = invocation.getArgument(0);
            return new CodeChunker.CodeChunkResult(
                List.of(new ChunkDraft("CODE", path, 0, "chunk of " + path, 1, "lexical " + path, Map.of("path", path))),
                "[{\"name\":\"chunk\"}]"
            );
        });

        service = new KnowledgeIngestionService(
            baseMapper,
            knowledgeBaseService,
            mock(KnowledgeDocumentMapper.class),
            fileMapper,
            chunkMapper,
            jobService,
            storage,
            new KnowledgeProperties(),
            mock(DocumentParsingService.class),
            mock(DocumentChunker.class),
            codeChunker,
            mock(CodeArchiveExtractor.class),
            embeddingGateway,
            jdbcTemplate,
            JsonMapper.builder().build(),
            mock(MessageSource.class)
        );
    }

    @Test
    void reindexRepositoryOnlyRebuildsChangedAndNewFilesAndRemovesDeletedOnes() throws Exception {
        write("src/A.java", "class A {}");
        write("src/B.java", "class B { int next; }");
        write("src/D.java", "class D {}");

        KnowledgeFileEntity unchangedA = existingFile(101L, "src/A.java", "class A {}");
        KnowledgeFileEntity changedB = existingFile(102L, "src/B.java", "class B { int old; }");
        KnowledgeFileEntity removedC = existingFile(103L, "src/C.java", "class C {}");
        when(fileMapper.selectListByQuery(any())).thenReturn(List.of(unchangedA, changedB, removedC));

        service.reindex(KB_ID, "job-1", USER_ID);

        ArgumentCaptor<KnowledgeChunkEntity> insertedChunks = ArgumentCaptor.forClass(KnowledgeChunkEntity.class);
        verify(chunkMapper, times(2)).insert(insertedChunks.capture());
        assertThat(insertedChunks.getAllValues())
            .extracting(KnowledgeChunkEntity::getSourceRef)
            .containsExactlyInAnyOrder("src/B.java", "src/D.java");

        verify(codeChunker).chunk(eq("src/B.java"), anyString(), anyString());
        verify(codeChunker).chunk(eq("src/D.java"), anyString(), anyString());
        verify(codeChunker, never()).chunk(eq("src/A.java"), anyString(), anyString());
        verify(codeChunker, never()).chunk(eq("src/C.java"), anyString(), anyString());

        verify(fileMapper).update(changedB, false);
        verify(fileMapper, never()).update(unchangedA, false);
        verify(fileMapper).insert(any(KnowledgeFileEntity.class));
        verify(fileMapper).deleteById(103L);
        verify(fileMapper, never()).deleteById(101L);
        verify(chunkMapper, times(2)).deleteByQuery(any());
        verify(jobService).markSuccess(eq("job-1"), anyString());
    }

    @Test
    void reindexClearsVectorsProducedByAnotherEmbeddingModel() throws Exception {
        write("src/E.java", "class E {}");
        when(fileMapper.selectListByQuery(any())).thenReturn(List.of());
        EmbeddingSettings settings = new EmbeddingSettings(
            "Ollama", "http://localhost:11434", null, "qwen3-embedding:0.8b", 1024
        );
        when(embeddingGateway.getSettings(USER_ID)).thenReturn(settings);
        KnowledgeChunkEntity oldModelChunk = new KnowledgeChunkEntity();
        oldModelChunk.setId(1L);
        oldModelChunk.setKbId(KB_ID);
        oldModelChunk.setEmbeddingModel("old-embedding-model");
        when(chunkMapper.selectListByQuery(any())).thenReturn(List.of(oldModelChunk));

        service.reindex(KB_ID, "job-2", USER_ID);

        verify(jdbcTemplate).update(
            contains("UPDATE knowledge_chunks SET embedding = NULL, embedding_model = NULL"),
            eq(KB_ID),
            eq("qwen3-embedding:0.8b")
        );
        verify(knowledgeBaseService).updateStatus(
            eq(KB_ID),
            eq("READY"),
            eq("FULL"),
            eq("qwen3-embedding:0.8b"),
            eq(1024),
            any(),
            any(),
            any()
        );
        verify(jobService).markSuccess(eq("job-2"), anyString());
    }

    private void write(String relativePath, String content) throws Exception {
        Path target = repoRoot.resolve(relativePath);
        Files.createDirectories(target.getParent());
        Files.writeString(target, content, StandardCharsets.UTF_8);
    }

    private KnowledgeFileEntity existingFile(long id, String path, String content) throws Exception {
        KnowledgeFileEntity entity = new KnowledgeFileEntity();
        entity.setId(id);
        entity.setKbId(KB_ID);
        entity.setUserId(USER_ID);
        entity.setPath(path);
        entity.setLanguage("java");
        entity.setSizeBytes((long) content.getBytes(StandardCharsets.UTF_8).length);
        entity.setSha256(sha256(content));
        entity.setLineCount(1);
        entity.setIsIndexed(true);
        entity.setOutlineJson("[]");
        return entity;
    }

    private String sha256(String content) throws Exception {
        return HexFormat.of().formatHex(
            MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8))
        );
    }
}
