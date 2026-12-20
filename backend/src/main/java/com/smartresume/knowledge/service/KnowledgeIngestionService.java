package com.smartresume.knowledge.service;

import com.mybatisflex.core.query.QueryWrapper;
import com.smartresume.common.exception.AppException;
import com.smartresume.knowledge.config.KnowledgeProperties;
import com.smartresume.knowledge.domain.KnowledgeBaseEntity;
import com.smartresume.knowledge.domain.KnowledgeChunkEntity;
import com.smartresume.knowledge.domain.KnowledgeDocumentEntity;
import com.smartresume.knowledge.domain.KnowledgeFileEntity;
import com.smartresume.knowledge.domain.table.KnowledgeBaseEntityTableDef;
import com.smartresume.knowledge.domain.table.KnowledgeChunkEntityTableDef;
import com.smartresume.knowledge.domain.table.KnowledgeDocumentEntityTableDef;
import com.smartresume.knowledge.domain.table.KnowledgeFileEntityTableDef;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeStats;
import com.smartresume.knowledge.embedding.EmbeddingGateway;
import com.smartresume.knowledge.embedding.EmbeddingResult;
import com.smartresume.knowledge.mapper.KnowledgeBaseMapper;
import com.smartresume.knowledge.mapper.KnowledgeChunkMapper;
import com.smartresume.knowledge.mapper.KnowledgeDocumentMapper;
import com.smartresume.knowledge.mapper.KnowledgeFileMapper;
import com.smartresume.ai.dto.EmbeddingSettings;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Background ingestion worker. Methods are intentionally not wrapped in one long transaction:
 * job progress and per-file status need to be visible while embedding calls are running.
 */
@Service
public class KnowledgeIngestionService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeIngestionService.class);

    private final KnowledgeBaseMapper baseMapper;
    private final KnowledgeBaseService knowledgeBaseService;
    private final KnowledgeDocumentMapper documentMapper;
    private final KnowledgeFileMapper fileMapper;
    private final KnowledgeChunkMapper chunkMapper;
    private final KnowledgeJobService jobService;
    private final KnowledgeStorage storage;
    private final KnowledgeProperties properties;
    private final DocumentParsingService documentParsingService;
    private final DocumentChunker documentChunker;
    private final CodeChunker codeChunker;
    private final CodeArchiveExtractor archiveExtractor;
    private final EmbeddingGateway embeddingGateway;
    private final JdbcTemplate jdbcTemplate;
    private final JsonMapper jsonMapper;
    private final MessageSource messageSource;

    public KnowledgeIngestionService(
        KnowledgeBaseMapper baseMapper,
        KnowledgeBaseService knowledgeBaseService,
        KnowledgeDocumentMapper documentMapper,
        KnowledgeFileMapper fileMapper,
        KnowledgeChunkMapper chunkMapper,
        KnowledgeJobService jobService,
        KnowledgeStorage storage,
        KnowledgeProperties properties,
        DocumentParsingService documentParsingService,
        DocumentChunker documentChunker,
        CodeChunker codeChunker,
        CodeArchiveExtractor archiveExtractor,
        EmbeddingGateway embeddingGateway,
        JdbcTemplate jdbcTemplate,
        JsonMapper jsonMapper,
        MessageSource messageSource
    ) {
        this.baseMapper = baseMapper;
        this.knowledgeBaseService = knowledgeBaseService;
        this.documentMapper = documentMapper;
        this.fileMapper = fileMapper;
        this.chunkMapper = chunkMapper;
        this.jobService = jobService;
        this.storage = storage;
        this.properties = properties;
        this.documentParsingService = documentParsingService;
        this.documentChunker = documentChunker;
        this.codeChunker = codeChunker;
        this.archiveExtractor = archiveExtractor;
        this.embeddingGateway = embeddingGateway;
        this.jdbcTemplate = jdbcTemplate;
        this.jsonMapper = jsonMapper;
        this.messageSource = messageSource;
    }

    public void ingestDocuments(String kbId, String jobId, long userId) {
        jobService.markRunning(jobId);
        try {
            KnowledgeDocumentEntityTableDef t = KnowledgeDocumentEntityTableDef.KNOWLEDGE_DOCUMENT_ENTITY;
            List<KnowledgeDocumentEntity> documents = documentMapper.selectListByQuery(
                QueryWrapper.create().where(t.KB_ID.eq(kbId)).and(t.STATUS.eq("PENDING")).orderBy(t.CREATED_AT, true)
            );
            if (documents.isEmpty()) {
                throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.noPendingDocuments");
            }
            IndexOutcome outcome = indexDocuments(kbId, jobId, userId, documents);
            String status = outcome.indexedCount() == 0 ? "FAILED"
                : (outcome.anyFailed() || outcome.anyDegraded() ? "PARTIAL" : "READY");
            finalizeKb(kbId, jobId, userId, "DOCUMENT", status, outcome.errorMessage(), null, documents.size(), true);
        } catch (Exception e) {
            failJob(kbId, jobId, resolveError(e), "FAILED");
        }
    }

    public void ingestRepository(String kbId, String jobId, long userId, Path zipPath) {
        jobService.markRunning(jobId);
        try {
            jobService.updateProgress(jobId, 3, 0, "Extracting archive");
            Path repoRoot = storage.repositoryRoot(userId, kbId);
            CodeArchiveExtractor.ExtractionResult extraction = archiveExtractor.extract(zipPath, repoRoot);
            try {
                Files.deleteIfExists(zipPath);
            } catch (IOException ignored) {
                // best effort cleanup
            }
            jobService.updateTotalFiles(jobId, extraction.extractedFiles());
            jobService.updateProgress(jobId, 12, 0, "Indexing code files");
            // A repository upload replaces the previous index for this knowledge base.
            KnowledgeChunkEntityTableDef ct = KnowledgeChunkEntityTableDef.KNOWLEDGE_CHUNK_ENTITY;
            KnowledgeFileEntityTableDef ft = KnowledgeFileEntityTableDef.KNOWLEDGE_FILE_ENTITY;
            chunkMapper.deleteByQuery(QueryWrapper.create().where(ct.KB_ID.eq(kbId)));
            fileMapper.deleteByQuery(QueryWrapper.create().where(ft.KB_ID.eq(kbId)));
            RepoOutcome repo = indexRepositoryFiles(kbId, jobId, userId, repoRoot, extraction.skippedFiles());
            String repoMap = buildRepoMap(kbId, repoRoot);
            boolean eligibleForFull = repo.fileCount() <= properties.getFullMaxFiles()
                && repo.totalBytes() <= properties.getFullMaxTextBytes();
            finalizeKb(kbId, jobId, userId, "CODE", "READY", null, repoMap, repo.fileCount(), eligibleForFull);
        } catch (Exception e) {
            failJob(kbId, jobId, resolveError(e), "FAILED");
        }
    }

    public void reindex(String kbId, String jobId, long userId) {
        jobService.markRunning(jobId);
        try {
            KnowledgeBaseEntity kb = baseMapper.selectOneById(kbId);
            if (kb == null) {
                throw AppException.of(HttpStatus.NOT_FOUND, "error.knowledge.notFound");
            }
            if ("DOCUMENT".equals(kb.getType())) {
                KnowledgeDocumentEntityTableDef t = KnowledgeDocumentEntityTableDef.KNOWLEDGE_DOCUMENT_ENTITY;
                List<KnowledgeDocumentEntity> documents = documentMapper.selectListByQuery(
                    QueryWrapper.create().where(t.KB_ID.eq(kbId)).orderBy(t.CREATED_AT, true)
                );
                if (documents.isEmpty()) {
                    throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.noPendingDocuments");
                }
                IndexOutcome outcome = indexDocuments(kbId, jobId, userId, documents);
                String status = outcome.indexedCount() == 0 ? "FAILED"
                    : (outcome.anyFailed() || outcome.anyDegraded() ? "PARTIAL" : "READY");
                finalizeKb(kbId, jobId, userId, "DOCUMENT", status, outcome.errorMessage(), null, documents.size(), true);
            } else {
                Path repoRoot = storage.repositoryRoot(userId, kbId);
                if (!Files.isDirectory(repoRoot)) {
                    throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.workspaceMissing");
                }
                List<Path> files;
                try (Stream<Path> walk = Files.walk(repoRoot)) {
                    files = walk.filter(Files::isRegularFile).sorted().toList();
                }
                if (files.isEmpty()) {
                    throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.workspaceMissing");
                }
                jobService.updateTotalFiles(jobId, files.size());
                jobService.updateProgress(jobId, 12, 0, "Reindexing code files");
                RepoOutcome repo = indexRepositoryFiles(kbId, jobId, userId, repoRoot, 0);
                String repoMap = buildRepoMap(kbId, repoRoot);
                boolean eligibleForFull = repo.fileCount() <= properties.getFullMaxFiles()
                    && repo.totalBytes() <= properties.getFullMaxTextBytes();
                finalizeKb(kbId, jobId, userId, "CODE", "READY", null, repoMap, repo.fileCount(), eligibleForFull);
            }
        } catch (Exception e) {
            failJob(kbId, jobId, resolveError(e), "FAILED");
        }
    }

    private IndexOutcome indexDocuments(String kbId, String jobId, long userId, List<KnowledgeDocumentEntity> documents) {
        int processed = 0;
        int indexedCount = 0;
        boolean anyFailed = false;
        boolean anyDegraded = false;
        List<String> errors = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        KnowledgeChunkEntityTableDef ct = KnowledgeChunkEntityTableDef.KNOWLEDGE_CHUNK_ENTITY;
        for (KnowledgeDocumentEntity document : documents) {
            jobService.updateProgress(jobId, 10 + (int) (40.0 * processed / Math.max(1, documents.size())),
                processed, "Parsing " + document.getFilename());
            try {
                Path file = Path.of(document.getStoragePath());
                if (!Files.isRegularFile(file)) {
                    throw new DocumentParseException("Stored document file is missing");
                }
                ParsedDocument parsed = documentParsingService.parse(file, document.getFilename(), document.getMimeType());
                if (parsed.markdown() == null || parsed.markdown().isBlank()) {
                    throw new DocumentParseException("No text could be extracted from the document");
                }
                List<ChunkDraft> drafts = documentChunker.chunk(document.getId(), document.getFilename(), parsed.markdown());
                if (drafts.isEmpty()) {
                    throw new DocumentParseException("No chunks could be produced from the document");
                }
                chunkMapper.deleteByQuery(
                    QueryWrapper.create().where(ct.KB_ID.eq(kbId)).and(ct.SOURCE_REF.eq(document.getId()))
                );
                for (ChunkDraft draft : drafts) {
                    insertChunk(kbId, userId, "DOCUMENT", document.getId(), draft, now);
                }
                document.setStatus(parsed.degraded() ? "PARTIAL" : "READY");
                document.setErrorMessage(parsed.degraded() ? parsed.warning() : null);
                document.setPageCount(parsed.pageCount());
                Map<String, Object> metadata = new LinkedHashMap<>();
                metadata.put("parser", parsed.parser());
                metadata.put("degraded", parsed.degraded());
                metadata.put("chunkCount", drafts.size());
                document.setMetadataJson(jsonMapper.writeValueAsString(metadata));
                document.setUpdatedAt(now);
                // ignoreNulls=false so a recovered document clears its previous error_message.
                documentMapper.update(document, false);
                indexedCount++;
                if (parsed.degraded()) {
                    anyDegraded = true;
                    errors.add(document.getFilename() + ": " + parsed.warning());
                }
            } catch (Exception e) {
                anyFailed = true;
                String message = resolveError(e);
                document.setStatus("FAILED");
                document.setErrorMessage(message);
                document.setUpdatedAt(now);
                documentMapper.update(document);
                errors.add(document.getFilename() + ": " + message);
                log.warn("Document ingestion failed (kbId={}, documentId={}): {}", kbId, document.getId(), message);
            }
            processed++;
            jobService.updateProgress(jobId, 10 + (int) (40.0 * processed / Math.max(1, documents.size())),
                processed, null);
        }
        String joinedErrors = String.join("; ", errors);
        return new IndexOutcome(indexedCount, anyFailed, anyDegraded,
            joinedErrors.isBlank() ? null : truncate(joinedErrors, 1800));
    }

    private RepoOutcome indexRepositoryFiles(
        String kbId,
        String jobId,
        long userId,
        Path repoRoot,
        int skippedFiles
    ) throws IOException {
        List<Path> paths;
        try (Stream<Path> walk = Files.walk(repoRoot)) {
            paths = walk.filter(Files::isRegularFile).sorted().toList();
        }
        if (paths.isEmpty()) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.noIndexableFiles");
        }
        int total = paths.size();
        int processed = 0;
        long totalBytes = 0;
        LocalDateTime now = LocalDateTime.now();
        KnowledgeFileEntityTableDef ft = KnowledgeFileEntityTableDef.KNOWLEDGE_FILE_ENTITY;
        Map<String, KnowledgeFileEntity> existingByPath = new HashMap<>();
        for (KnowledgeFileEntity existing : fileMapper.selectListByQuery(
            QueryWrapper.create().where(ft.KB_ID.eq(kbId))
        )) {
            existingByPath.put(existing.getPath(), existing);
        }
        Set<String> seenPaths = new HashSet<>();
        for (Path path : paths) {
            byte[] bytes = Files.readAllBytes(path);
            totalBytes += bytes.length;
            String relativePath = repoRoot.relativize(path).toString().replace('\\', '/');
            seenPaths.add(relativePath);
            KnowledgeFileEntity existing = existingByPath.get(relativePath);
            String sha256 = sha256(bytes);
            if (existing != null && sha256 != null && sha256.equals(existing.getSha256())) {
                // Unchanged since the last index: keep its file row, chunks and vectors.
                processed++;
                jobService.updateProgress(jobId, 15 + (int) (40.0 * processed / Math.max(1, total)),
                    processed, "Indexed " + relativePath);
                continue;
            }
            String text = new String(bytes, StandardCharsets.UTF_8);
            if (text.indexOf('\u0000') >= 0) {
                if (existing != null) {
                    deleteFileIndex(kbId, existing);
                }
                processed++;
                jobService.updateProgress(jobId, 15 + (int) (40.0 * processed / Math.max(1, total)),
                    processed, "Indexed " + relativePath);
                continue;
            }
            String language = CodeLanguageRules.detectLanguage(relativePath);
            CodeChunker.CodeChunkResult result = codeChunker.chunk(relativePath, language, text);
            int lineCount = countLines(text);
            if (existing != null) {
                KnowledgeChunkEntityTableDef ct = KnowledgeChunkEntityTableDef.KNOWLEDGE_CHUNK_ENTITY;
                chunkMapper.deleteByQuery(
                    QueryWrapper.create().where(ct.KB_ID.eq(kbId)).and(ct.SOURCE_REF.eq(relativePath))
                );
                existing.setLanguage(language);
                existing.setSizeBytes((long) bytes.length);
                existing.setSha256(sha256);
                existing.setLineCount(lineCount);
                existing.setIsIndexed(!result.chunks().isEmpty());
                existing.setOutlineJson(result.outlineJson());
                existing.setUpdatedAt(now);
                fileMapper.update(existing, false);
            } else {
                KnowledgeFileEntity fileEntity = new KnowledgeFileEntity();
                fileEntity.setKbId(kbId);
                fileEntity.setUserId(userId);
                fileEntity.setPath(relativePath);
                fileEntity.setLanguage(language);
                fileEntity.setSizeBytes((long) bytes.length);
                fileEntity.setSha256(sha256);
                fileEntity.setLineCount(lineCount);
                fileEntity.setIsIndexed(!result.chunks().isEmpty());
                fileEntity.setOutlineJson(result.outlineJson());
                fileEntity.setUpdatedAt(now);
                fileMapper.insert(fileEntity);
            }
            for (ChunkDraft draft : result.chunks()) {
                insertChunk(kbId, userId, "CODE", relativePath, draft, now);
            }
            processed++;
            jobService.updateProgress(jobId, 15 + (int) (40.0 * processed / Math.max(1, total)),
                processed, "Indexed " + relativePath);
        }
        for (KnowledgeFileEntity existing : existingByPath.values()) {
            if (!seenPaths.contains(existing.getPath())) {
                deleteFileIndex(kbId, existing);
            }
        }
        if (processed == 0) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.noIndexableFiles");
        }
        return new RepoOutcome(processed, totalBytes, skippedFiles);
    }

    private void deleteFileIndex(String kbId, KnowledgeFileEntity file) {
        KnowledgeChunkEntityTableDef ct = KnowledgeChunkEntityTableDef.KNOWLEDGE_CHUNK_ENTITY;
        chunkMapper.deleteByQuery(
            QueryWrapper.create().where(ct.KB_ID.eq(kbId)).and(ct.SOURCE_REF.eq(file.getPath()))
        );
        if (file.getId() != null) {
            fileMapper.deleteById(file.getId());
            return;
        }
        KnowledgeFileEntityTableDef ft = KnowledgeFileEntityTableDef.KNOWLEDGE_FILE_ENTITY;
        fileMapper.deleteByQuery(
            QueryWrapper.create().where(ft.KB_ID.eq(kbId)).and(ft.PATH.eq(file.getPath()))
        );
    }

    private void insertChunk(
        String kbId,
        long userId,
        String sourceType,
        String sourceRef,
        ChunkDraft draft,
        LocalDateTime now
    ) {
        KnowledgeChunkEntity entity = new KnowledgeChunkEntity();
        entity.setKbId(kbId);
        entity.setUserId(userId);
        entity.setSourceType(sourceType);
        entity.setSourceRef(sourceRef);
        entity.setChunkIndex(draft.chunkIndex());
        entity.setContent(draft.content());
        entity.setTokenCount(draft.tokenCount());
        entity.setMetadataJson(writeJson(draft.metadata()));
        entity.setLexicalText(draft.lexicalText());
        entity.setEmbeddingModel(null);
        entity.setCreatedAt(now);
        chunkMapper.insert(entity);
    }

    private void finalizeKb(
        String kbId,
        String jobId,
        long userId,
        String type,
        String baseStatus,
        String baseError,
        String repoMap,
        int processedFiles,
        boolean eligibleForFullEmbedding
    ) {
        EmbeddingOutcome embedding;
        try {
            embedding = embedChunks(kbId, jobId, userId, processedFiles, eligibleForFullEmbedding);
        } catch (Exception e) {
            embedding = new EmbeddingOutcome("LEXICAL_ONLY", null, null, false, true, resolveError(e), 0, 0);
        }
        KnowledgeStats stats = knowledgeBaseService.computeStats(kbId, type);
        String status = baseStatus;
        String error = baseError;
        if (embedding.embeddingFailed()) {
            status = "PARTIAL";
            error = combine(error, "Embedding failed: " + embedding.error());
        }
        knowledgeBaseService.updateStatus(
            kbId,
            status,
            embedding.indexMode(),
            embedding.embeddingModel(),
            embedding.embeddingDim(),
            stats,
            repoMap,
            error
        );
        String summary = "Indexed " + stats.chunkCount() + " chunks ("
            + stats.embeddedChunkCount() + " embedded, mode=" + embedding.indexMode() + ")";
        if ("FAILED".equals(status) || embedding.embeddingFailed()) {
            jobService.markFailed(jobId, error == null ? summary : error);
        } else {
            jobService.markSuccess(jobId, baseError == null ? summary : summary + "; warnings: " + baseError);
        }
    }

    private EmbeddingOutcome embedChunks(
        String kbId,
        String jobId,
        long userId,
        int processedFiles,
        boolean eligibleForFullEmbedding
    ) {
        KnowledgeChunkEntityTableDef t = KnowledgeChunkEntityTableDef.KNOWLEDGE_CHUNK_ENTITY;
        EmbeddingSettings settings = embeddingGateway.getSettings(userId);
        boolean embeddingConfigured = settings != null && settings.configured();
        if (embeddingConfigured) {
            // Incremental reindex keeps unchanged chunks; vectors produced by another model
            // are invalid in this vector space and must be re-embedded, not reused.
            jdbcTemplate.update(
                "UPDATE knowledge_chunks SET embedding = NULL, embedding_model = NULL "
                    + "WHERE kb_id = ? AND embedding_model IS NOT NULL AND embedding_model <> ?",
                kbId,
                settings.modelName()
            );
        }
        List<KnowledgeChunkEntity> chunks = chunkMapper.selectListByQuery(
            QueryWrapper.create().where(t.KB_ID.eq(kbId)).orderBy(t.ID, true)
        );
        int total = chunks.size();
        long alreadyEmbedded = chunks.stream()
            .filter(c -> c.getEmbeddingModel() != null && !c.getEmbeddingModel().isBlank())
            .count();
        if (!embeddingConfigured) {
            return new EmbeddingOutcome("LEXICAL_ONLY", null, null, false, false, null,
                (int) alreadyEmbedded, total);
        }
        if (!eligibleForFullEmbedding || total > properties.getMaxChunksPerKb()) {
            return new EmbeddingOutcome("LITE", null, null, false, false, null,
                (int) alreadyEmbedded, total);
        }
        if (total == 0) {
            return new EmbeddingOutcome("LEXICAL_ONLY", settings.modelName(), settings.dimensions(), false, false, null, 0, 0);
        }
        List<KnowledgeChunkEntity> pending = chunks.stream()
            .filter(c -> c.getEmbeddingModel() == null || c.getEmbeddingModel().isBlank())
            .toList();
        int embedded = (int) alreadyEmbedded;
        Integer dimensions = settings.dimensions();
        boolean attempted = false;
        try {
            int batchSize = Math.max(1, properties.getEmbeddingBatchSize());
            for (int start = 0; start < pending.size(); start += batchSize) {
                List<KnowledgeChunkEntity> batch = pending.subList(start, Math.min(pending.size(), start + batchSize));
                List<String> inputs = batch.stream()
                    .map(c -> c.getLexicalText() != null && !c.getLexicalText().isBlank() ? c.getLexicalText() : c.getContent())
                    .toList();
                EmbeddingResult result = embeddingGateway.embed(settings, inputs);
                attempted = true;
                dimensions = result.dimensions();
                for (int i = 0; i < batch.size(); i++) {
                    KnowledgeChunkEntity chunk = batch.get(i);
                    jdbcTemplate.update(
                        "UPDATE knowledge_chunks SET embedding = ?::vector, embedding_model = ?, token_count = COALESCE(token_count, 0) WHERE id = ?",
                        EmbeddingGateway.toVectorLiteral(result.vectors().get(i)),
                        settings.modelName(),
                        chunk.getId()
                    );
                }
                embedded += batch.size();
                jobService.updateProgress(
                    jobId,
                    55 + (int) (40.0 * embedded / Math.max(1, total)),
                    processedFiles,
                    "Embedding " + embedded + "/" + total
                );
            }
        } catch (Exception e) {
            String message = resolveError(e);
            log.warn("Embedding failed (kbId={}): {}", kbId, message);
            return new EmbeddingOutcome(
                embedded > 0 ? "FULL" : "LEXICAL_ONLY",
                embedded > 0 || attempted ? settings.modelName() : null,
                dimensions,
                attempted,
                true,
                message,
                embedded,
                total
            );
        }
        return new EmbeddingOutcome("FULL", settings.modelName(), dimensions, attempted, false, null, embedded, total);
    }

    private String buildRepoMap(String kbId, Path repoRoot) {
        KnowledgeFileEntityTableDef ft = KnowledgeFileEntityTableDef.KNOWLEDGE_FILE_ENTITY;
        List<KnowledgeFileEntity> files = fileMapper.selectListByQuery(
            QueryWrapper.create().where(ft.KB_ID.eq(kbId)).orderBy(ft.PATH, true)
        );
        Map<String, Long> languages = new TreeMap<>();
        Map<String, Long> topDirs = new TreeMap<>();
        List<String> entries = new ArrayList<>();
        for (KnowledgeFileEntity file : files) {
            String language = file.getLanguage() == null ? "unknown" : file.getLanguage();
            languages.merge(language, 1L, Long::sum);
            String path = file.getPath();
            int slash = path.indexOf('/');
            String dir = slash > 0 ? path.substring(0, slash) : ".";
            topDirs.merge(dir, 1L, Long::sum);
            String lower = path.toLowerCase(Locale.ROOT);
            if (entries.size() < 20 && (lower.contains("controller") || lower.contains("application")
                || lower.contains("service") || lower.contains("main.") || lower.contains("index.")
                || lower.contains("app.") || lower.contains("router"))) {
                entries.add(path);
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Files: ").append(files.size()).append('\n');
        sb.append("Languages: ").append(languages).append('\n');
        sb.append("Top-level directories: ").append(topDirs).append('\n');
        sb.append("Entry/module candidates:\n");
        for (String entry : entries) {
            sb.append("- ").append(entry).append('\n');
        }
        for (String readmeName : List.of("README.md", "README.zh-CN.md", "readme.md", "README.txt")) {
            Path readme = repoRoot.resolve(readmeName);
            if (Files.isRegularFile(readme)) {
                try {
                    String content = Files.readString(readme, StandardCharsets.UTF_8);
                    sb.append("README (").append(readmeName).append(") excerpt:\n")
                        .append(truncate(content.strip(), 1200)).append('\n');
                } catch (IOException ignored) {
                    // ignore unreadable readme
                }
                break;
            }
        }
        // If the zip has a single top-level wrapper directory, also look one level deep for README.
        if (!sb.toString().contains("README (")) {
            try (Stream<Path> children = Files.list(repoRoot)) {
                for (Path child : children.filter(Files::isDirectory).toList()) {
                    Path nested = child.resolve("README.md");
                    if (Files.isRegularFile(nested)) {
                        String content = Files.readString(nested, StandardCharsets.UTF_8);
                        sb.append("README excerpt:\n").append(truncate(content.strip(), 1200)).append('\n');
                        break;
                    }
                }
            } catch (IOException ignored) {
                // ignore
            }
        }
        return truncate(sb.toString(), 6000);
    }

    private void failJob(String kbId, String jobId, String error, String status) {
        log.warn("Knowledge job failed (kbId={}, jobId={}): {}", kbId, jobId, error);
        try {
            KnowledgeBaseEntity kb = baseMapper.selectOneById(kbId);
            if (kb != null) {
                KnowledgeStats stats = knowledgeBaseService.computeStats(kbId, kb.getType());
                knowledgeBaseService.updateStatus(kbId, status, null, null, null, stats, null, truncate(error, 1800));
            }
        } catch (Exception e) {
            log.warn("Failed to update knowledge base status after job failure (kbId={}): {}", kbId, e.getMessage());
        }
        jobService.markFailed(jobId, error);
    }

    private String resolveError(Throwable e) {
        if (e instanceof AppException appException && appException.hasMessageKey()) {
            try {
                String resolved = messageSource.getMessage(
                    appException.getMessageKey(),
                    appException.getMessageArgs(),
                    appException.getMessageKey(),
                    LocaleContextHolder.getLocale()
                );
                return truncate(resolved, 1800);
            } catch (Exception ignored) {
                return truncate(appException.getMessageKey(), 1800);
            }
        }
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            message = e.getClass().getSimpleName();
        }
        return truncate(message, 1800);
    }

    private String writeJson(Object value) {
        try {
            return jsonMapper.writeValueAsString(value);
        } catch (RuntimeException e) {
            return "{}";
        }
    }

    private String combine(String first, String second) {
        if (first == null || first.isBlank()) {
            return second;
        }
        if (second == null || second.isBlank()) {
            return first;
        }
        return truncate(first + "; " + second, 1800);
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private int countLines(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int count = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                count++;
            }
        }
        return text.endsWith("\n") ? count - 1 : count;
    }

    private String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            return null;
        }
    }

    private record IndexOutcome(int indexedCount, boolean anyFailed, boolean anyDegraded, String errorMessage) {
    }

    private record RepoOutcome(int fileCount, long totalBytes, int skippedFiles) {
    }

    private record EmbeddingOutcome(
        String indexMode,
        String embeddingModel,
        Integer embeddingDim,
        boolean embeddingAttempted,
        boolean embeddingFailed,
        String error,
        int embeddedCount,
        int totalCount
    ) {
    }
}
