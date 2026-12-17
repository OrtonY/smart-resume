package com.smartresume.knowledge.service;

import com.smartresume.common.exception.AppException;
import com.smartresume.common.security.CurrentUserContext;
import com.smartresume.knowledge.config.KnowledgeProperties;
import com.smartresume.knowledge.domain.KnowledgeBaseEntity;
import com.smartresume.knowledge.domain.KnowledgeDocumentEntity;
import com.smartresume.knowledge.domain.KnowledgeJobEntity;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeUploadResponse;
import com.smartresume.knowledge.mapper.KnowledgeDocumentMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class KnowledgeUploadService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeUploadService.class);

    private final KnowledgeBaseService knowledgeBaseService;
    private final KnowledgeDocumentMapper documentMapper;
    private final KnowledgeJobService jobService;
    private final KnowledgeStorage storage;
    private final KnowledgeProperties properties;
    private final DocumentParsingService documentParsingService;
    private final CodeArchiveExtractor archiveExtractor;
    private final KnowledgeIngestionService ingestionService;
    private final TaskExecutor taskExecutor;

    public KnowledgeUploadService(
        KnowledgeBaseService knowledgeBaseService,
        KnowledgeDocumentMapper documentMapper,
        KnowledgeJobService jobService,
        KnowledgeStorage storage,
        KnowledgeProperties properties,
        DocumentParsingService documentParsingService,
        CodeArchiveExtractor archiveExtractor,
        KnowledgeIngestionService ingestionService,
        @Qualifier("knowledgeTaskExecutor") TaskExecutor taskExecutor
    ) {
        this.knowledgeBaseService = knowledgeBaseService;
        this.documentMapper = documentMapper;
        this.jobService = jobService;
        this.storage = storage;
        this.properties = properties;
        this.documentParsingService = documentParsingService;
        this.archiveExtractor = archiveExtractor;
        this.ingestionService = ingestionService;
        this.taskExecutor = taskExecutor;
    }

    public KnowledgeUploadResponse uploadDocuments(String kbId, List<MultipartFile> files) {
        long userId = CurrentUserContext.requireUserId();
        KnowledgeBaseEntity kb = knowledgeBaseService.requireOwned(kbId, userId);
        if (!"DOCUMENT".equals(kb.getType())) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.documentKbRequired");
        }
        if (files == null || files.isEmpty()) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.fileRequired");
        }
        for (MultipartFile file : files) {
            if (file == null || file.isEmpty()) {
                throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.fileRequired");
            }
            String filename = cleanOriginalFilename(file);
            if (!documentParsingService.isSupported(filename)) {
                throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.unsupportedFile", filename);
            }
            if (file.getSize() > properties.getMaxDocumentBytes()) {
                throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.documentTooLarge", filename);
            }
        }
        LocalDateTime now = LocalDateTime.now();
        Path dir = storage.documentDir(userId, kbId);
        storage.ensureDirectory(dir);
        List<KnowledgeDocumentEntity> created = new ArrayList<>();
        try {
            for (MultipartFile file : files) {
                String filename = cleanOriginalFilename(file);
                String documentId = UUID.randomUUID().toString();
                Path target = storage.documentFile(userId, kbId, documentId, filename);
                try (var input = file.getInputStream()) {
                    Files.copy(input, target);
                }
                KnowledgeDocumentEntity document = new KnowledgeDocumentEntity();
                document.setId(documentId);
                document.setKbId(kbId);
                document.setUserId(userId);
                document.setFilename(filename);
                document.setMimeType(file.getContentType());
                document.setSizeBytes(file.getSize());
                document.setSha256(sha256(target));
                document.setStoragePath(target.toAbsolutePath().toString());
                document.setStatus("PENDING");
                document.setCreatedAt(now);
                document.setUpdatedAt(now);
                documentMapper.insert(document);
                created.add(document);
            }
        } catch (IOException e) {
            throw AppException.of(HttpStatus.INTERNAL_SERVER_ERROR, "error.knowledge.uploadFailed", e.getMessage());
        }
        KnowledgeJobEntity job = jobService.create(kbId, userId, "INGEST_DOCUMENT", created.size());
        markBaseProcessing(kbId);
        schedule(kbId, job.getId(), userId, () -> ingestionService.ingestDocuments(kbId, job.getId(), userId));
        return new KnowledgeUploadResponse(job.getId());
    }

    public KnowledgeUploadResponse uploadRepository(String kbId, MultipartFile file) {
        long userId = CurrentUserContext.requireUserId();
        KnowledgeBaseEntity kb = knowledgeBaseService.requireOwned(kbId, userId);
        if (!"CODE".equals(kb.getType())) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.codeKbRequired");
        }
        if (file == null || file.isEmpty()) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.fileRequired");
        }
        String original = file.getOriginalFilename();
        archiveExtractor.validateArchiveName(original == null || original.isBlank() ? "upload.zip" : original);
        if (file.getSize() > properties.getMaxArchiveBytes()) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.archiveTooLarge");
        }
        Path kbRoot = storage.kbRoot(userId, kbId);
        storage.ensureDirectory(kbRoot);
        Path zipPath = kbRoot.resolve("upload.zip").normalize();
        storage.ensureUnder(kbRoot, zipPath);
        try {
            Files.deleteIfExists(zipPath);
            try (var input = file.getInputStream()) {
                Files.copy(input, zipPath);
            }
        } catch (IOException e) {
            throw AppException.of(HttpStatus.INTERNAL_SERVER_ERROR, "error.knowledge.uploadFailed", e.getMessage());
        }
        KnowledgeJobEntity job = jobService.create(kbId, userId, "INGEST_REPO", 0);
        markBaseProcessing(kbId);
        schedule(kbId, job.getId(), userId, () -> ingestionService.ingestRepository(kbId, job.getId(), userId, zipPath));
        return new KnowledgeUploadResponse(job.getId());
    }

    public KnowledgeUploadResponse reindex(String kbId) {
        long userId = CurrentUserContext.requireUserId();
        KnowledgeBaseEntity kb = knowledgeBaseService.requireOwned(kbId, userId);
        if ("PROCESSING".equals(kb.getStatus())) {
            throw AppException.of(HttpStatus.CONFLICT, "error.knowledge.alreadyProcessing");
        }
        if ("EMPTY".equals(kb.getStatus())) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.nothingToReindex");
        }
        KnowledgeJobEntity job = jobService.create(kbId, userId, "REINDEX", 0);
        markBaseProcessing(kbId);
        schedule(kbId, job.getId(), userId, () -> ingestionService.reindex(kbId, job.getId(), userId));
        return new KnowledgeUploadResponse(job.getId());
    }

    private void markBaseProcessing(String kbId) {
        knowledgeBaseService.updateStatus(kbId, "PROCESSING", null, null, null, null, null, null);
    }

    private void schedule(String kbId, String jobId, long userId, Runnable task) {
        try {
            taskExecutor.execute(task);
        } catch (RuntimeException e) {
            log.error("Failed to schedule knowledge job (kbId={}, jobId={})", kbId, jobId, e);
            jobService.markFailed(jobId, "Failed to schedule ingestion job: " + e.getMessage());
            knowledgeBaseService.updateStatus(kbId, "FAILED", null, null, null, null, null,
                "Failed to schedule ingestion job: " + e.getMessage());
        }
    }

    private String cleanOriginalFilename(MultipartFile file) {
        String name = file.getOriginalFilename();
        if (name == null || name.isBlank()) {
            name = "document.txt";
        }
        name = name.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        name = name.replaceAll("[\\p{Cntrl}]", "").trim();
        if (name.isBlank()) {
            name = "document.txt";
        }
        return name.length() > 300 ? name.substring(name.length() - 300) : name;
    }

    private String sha256(Path file) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (var input = Files.newInputStream(file)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            return null;
        }
    }
}
