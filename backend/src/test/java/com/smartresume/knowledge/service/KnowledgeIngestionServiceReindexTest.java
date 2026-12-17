package com.smartresume.knowledge.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.smartresume.knowledge.config.KnowledgeProperties;
import com.smartresume.knowledge.domain.KnowledgeBaseEntity;
import com.smartresume.knowledge.domain.KnowledgeDocumentEntity;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeStats;
import com.smartresume.knowledge.embedding.EmbeddingGateway;
import com.smartresume.knowledge.mapper.KnowledgeBaseMapper;
import com.smartresume.knowledge.mapper.KnowledgeChunkMapper;
import com.smartresume.knowledge.mapper.KnowledgeDocumentMapper;
import com.smartresume.knowledge.mapper.KnowledgeFileMapper;
import com.smartresume.knowledge.mapper.KnowledgeJobMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.MessageSource;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

class KnowledgeIngestionServiceReindexTest {

    private static final long USER_ID = 7L;
    private static final String KB_ID = "kb-1";

    @TempDir
    Path tempDir;

    private KnowledgeBaseMapper baseMapper;
    private KnowledgeBaseService knowledgeBaseService;
    private KnowledgeDocumentMapper documentMapper;
    private KnowledgeJobService jobService;
    private DocumentParsingService documentParsingService;
    private DocumentChunker documentChunker;
    private EmbeddingGateway embeddingGateway;
    private KnowledgeIngestionService service;

    @BeforeEach
    void setUp() {
        baseMapper = mock(KnowledgeBaseMapper.class);
        knowledgeBaseService = mock(KnowledgeBaseService.class);
        documentMapper = mock(KnowledgeDocumentMapper.class);
        jobService = mock(KnowledgeJobService.class);
        documentParsingService = mock(DocumentParsingService.class);
        documentChunker = mock(DocumentChunker.class);
        embeddingGateway = mock(EmbeddingGateway.class);
        service = new KnowledgeIngestionService(
            baseMapper,
            knowledgeBaseService,
            documentMapper,
            mock(KnowledgeFileMapper.class),
            mock(KnowledgeChunkMapper.class),
            jobService,
            mock(KnowledgeStorage.class),
            new KnowledgeProperties(),
            documentParsingService,
            documentChunker,
            mock(CodeChunker.class),
            mock(CodeArchiveExtractor.class),
            embeddingGateway,
            mock(JdbcTemplate.class),
            JsonMapper.builder().build(),
            mock(MessageSource.class)
        );
    }

    @Test
    void successfulReindexClearsPreviousDocumentAndKnowledgeBaseErrors() throws Exception {
        KnowledgeBaseEntity kb = new KnowledgeBaseEntity();
        kb.setId(KB_ID);
        kb.setUserId(USER_ID);
        kb.setType("DOCUMENT");
        when(baseMapper.selectOneById(KB_ID)).thenReturn(kb);

        Path documentFile = tempDir.resolve("notes.md");
        Files.writeString(documentFile, "# Notes\n\nhello", StandardCharsets.UTF_8);
        KnowledgeDocumentEntity document = new KnowledgeDocumentEntity();
        document.setId("doc-1");
        document.setKbId(KB_ID);
        document.setUserId(USER_ID);
        document.setFilename("notes.md");
        document.setStoragePath(documentFile.toString());
        document.setStatus("PARTIAL");
        document.setErrorMessage("MinerU failed: previous error");
        when(documentMapper.selectListByQuery(any())).thenReturn(List.of(document));
        when(documentParsingService.parse(documentFile, "notes.md", null))
            .thenReturn(new ParsedDocument("# Notes\n\nhello", false, null, 1, "pdfbox"));
        when(documentChunker.chunk(eq("doc-1"), eq("notes.md"), anyString()))
            .thenReturn(List.of(new ChunkDraft("DOCUMENT", "doc-1", 0, "hello", 1, "hello", Map.of())));
        when(embeddingGateway.getSettings(USER_ID)).thenReturn(null);
        when(knowledgeBaseService.computeStats(KB_ID, "DOCUMENT")).thenReturn(KnowledgeStats.empty());

        service.reindex(KB_ID, "job-1", USER_ID);

        assertThat(document.getStatus()).isEqualTo("READY");
        assertThat(document.getErrorMessage()).isNull();
        verify(documentMapper).update(document, false);
        verify(knowledgeBaseService).updateStatus(
            KB_ID,
            "READY",
            "LEXICAL_ONLY",
            null,
            null,
            KnowledgeStats.empty(),
            null,
            null
        );
        verify(jobService).markSuccess(eq("job-1"), anyString());
    }
}
