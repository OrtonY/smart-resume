package com.smartresume.knowledge.service;

import com.mybatisflex.core.query.QueryWrapper;
import com.smartresume.common.exception.AppException;
import com.smartresume.common.security.CurrentUserContext;
import com.smartresume.knowledge.domain.KnowledgeBaseEntity;
import com.smartresume.knowledge.domain.KnowledgeChunkEntity;
import com.smartresume.knowledge.domain.KnowledgeDocumentEntity;
import com.smartresume.knowledge.domain.table.KnowledgeChunkEntityTableDef;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeDocumentContentResponse;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeFileContentResponse;
import com.smartresume.knowledge.mapper.KnowledgeChunkMapper;
import com.smartresume.knowledge.mapper.KnowledgeDocumentMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Read-only browsing of indexed knowledge content: repository source files for CODE bases and
 * extracted chunk text for DOCUMENT bases. Never triggers re-parsing or external calls.
 */
@Service
public class KnowledgeContentService {

    public static final int MAX_FILE_VIEW_BYTES = 512 * 1024;

    private final KnowledgeBaseService knowledgeBaseService;
    private final KnowledgeDocumentMapper documentMapper;
    private final KnowledgeChunkMapper chunkMapper;
    private final KnowledgeStorage storage;

    public KnowledgeContentService(
        KnowledgeBaseService knowledgeBaseService,
        KnowledgeDocumentMapper documentMapper,
        KnowledgeChunkMapper chunkMapper,
        KnowledgeStorage storage
    ) {
        this.knowledgeBaseService = knowledgeBaseService;
        this.documentMapper = documentMapper;
        this.chunkMapper = chunkMapper;
        this.storage = storage;
    }

    public KnowledgeFileContentResponse readRepositoryFile(String kbId, String requestedPath) {
        long userId = CurrentUserContext.requireUserId();
        KnowledgeBaseEntity kb = knowledgeBaseService.requireOwned(kbId, userId);
        if (!"CODE".equals(kb.getType())) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.codeKbViewRequired");
        }
        String relativePath = normalizeRelativePath(requestedPath);
        Path repoRoot = storage.repositoryRoot(userId, kbId);
        Path target = storage.resolveUnder(repoRoot, relativePath);
        if (!Files.isRegularFile(target) || Files.isSymbolicLink(target)) {
            throw AppException.of(HttpStatus.NOT_FOUND, "error.knowledge.fileNotFound");
        }
        long sizeBytes;
        try {
            sizeBytes = Files.size(target);
        } catch (IOException e) {
            throw AppException.of(HttpStatus.NOT_FOUND, "error.knowledge.fileNotFound");
        }
        int readLimit = Math.toIntExact(Math.min(sizeBytes, MAX_FILE_VIEW_BYTES));
        byte[] bytes = readLeadingBytes(target, readLimit);
        if (containsNul(bytes)) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.fileNotViewable");
        }
        boolean truncated = sizeBytes > MAX_FILE_VIEW_BYTES;
        String content = new String(bytes, StandardCharsets.UTF_8);
        String language = CodeLanguageRules.detectLanguage(relativePath);
        return new KnowledgeFileContentResponse(relativePath, language, content, truncated, sizeBytes);
    }

    public KnowledgeDocumentContentResponse readDocumentContent(String kbId, String documentId) {
        long userId = CurrentUserContext.requireUserId();
        KnowledgeBaseEntity kb = knowledgeBaseService.requireOwned(kbId, userId);
        if (!"DOCUMENT".equals(kb.getType())) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.documentKbViewRequired");
        }
        if (documentId == null || documentId.isBlank()) {
            throw AppException.of(HttpStatus.NOT_FOUND, "error.knowledge.documentNotFound");
        }
        KnowledgeDocumentEntity document = documentMapper.selectOneById(documentId);
        if (document == null
            || !kbId.equals(document.getKbId())
            || document.getUserId() == null
            || document.getUserId() != userId) {
            throw AppException.of(HttpStatus.NOT_FOUND, "error.knowledge.documentNotFound");
        }
        KnowledgeChunkEntityTableDef ct = KnowledgeChunkEntityTableDef.KNOWLEDGE_CHUNK_ENTITY;
        List<KnowledgeChunkEntity> chunks = chunkMapper.selectListByQuery(
            QueryWrapper.create()
                .where(ct.KB_ID.eq(kbId))
                .and(ct.SOURCE_REF.eq(documentId))
                .and(ct.SOURCE_TYPE.eq("DOCUMENT"))
                .orderBy(ct.CHUNK_INDEX, true)
                .orderBy(ct.ID, true)
        );
        String content = chunks.stream()
            .map(KnowledgeChunkEntity::getContent)
            .filter(part -> part != null && !part.isEmpty())
            .collect(Collectors.joining("\n\n"));
        return new KnowledgeDocumentContentResponse(
            document.getId(),
            document.getFilename(),
            document.getStatus(),
            document.getErrorMessage(),
            content
        );
    }

    private String normalizeRelativePath(String requestedPath) {
        if (requestedPath == null || requestedPath.isBlank()) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.pathEscape");
        }
        String normalized = requestedPath.replace('\\', '/').trim();
        if (normalized.contains("\u0000")
            || normalized.startsWith("/")
            || normalized.matches("^[A-Za-z]:.*")) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.pathEscape");
        }
        return normalized;
    }

    private byte[] readLeadingBytes(Path file, int limit) {
        byte[] buffer = new byte[limit];
        int total = 0;
        try (InputStream input = Files.newInputStream(file)) {
            while (total < limit) {
                int read = input.read(buffer, total, limit - total);
                if (read < 0) {
                    break;
                }
                total += read;
            }
        } catch (IOException e) {
            throw AppException.of(HttpStatus.NOT_FOUND, "error.knowledge.fileNotFound");
        }
        if (total == buffer.length) {
            return buffer;
        }
        byte[] result = new byte[total];
        System.arraycopy(buffer, 0, result, 0, total);
        return result;
    }

    private boolean containsNul(byte[] bytes) {
        for (byte b : bytes) {
            if (b == 0) {
                return true;
            }
        }
        return false;
    }
}
