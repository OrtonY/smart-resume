package com.smartresume.knowledge.service;

import com.mybatisflex.core.query.QueryWrapper;
import com.smartresume.common.exception.AppException;
import com.smartresume.common.security.CurrentUserContext;
import com.smartresume.knowledge.config.KnowledgeProperties;
import com.smartresume.knowledge.domain.KnowledgeBaseEntity;
import com.smartresume.knowledge.domain.KnowledgeChunkEntity;
import com.smartresume.knowledge.domain.KnowledgeDocumentEntity;
import com.smartresume.knowledge.domain.KnowledgeFileEntity;
import com.smartresume.knowledge.domain.KnowledgeJobEntity;
import com.smartresume.knowledge.domain.table.KnowledgeBaseEntityTableDef;
import com.smartresume.knowledge.domain.table.KnowledgeChunkEntityTableDef;
import com.smartresume.knowledge.domain.table.KnowledgeDocumentEntityTableDef;
import com.smartresume.knowledge.domain.table.KnowledgeFileEntityTableDef;
import com.smartresume.knowledge.domain.table.KnowledgeJobEntityTableDef;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeBaseCreateRequest;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeBaseResponse;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeDocumentResponse;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeFileResponse;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeJobResponse;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeStats;
import com.smartresume.knowledge.mapper.KnowledgeBaseMapper;
import com.smartresume.knowledge.mapper.KnowledgeChunkMapper;
import com.smartresume.knowledge.mapper.KnowledgeDocumentMapper;
import com.smartresume.knowledge.mapper.KnowledgeFileMapper;
import com.smartresume.knowledge.mapper.KnowledgeJobMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
public class KnowledgeBaseService {

    private final KnowledgeBaseMapper baseMapper;
    private final KnowledgeDocumentMapper documentMapper;
    private final KnowledgeFileMapper fileMapper;
    private final KnowledgeChunkMapper chunkMapper;
    private final KnowledgeJobMapper jobMapper;
    private final KnowledgeJobService jobService;
    private final KnowledgeStorage storage;
    private final KnowledgeProperties properties;
    private final JsonMapper jsonMapper;

    public KnowledgeBaseService(
        KnowledgeBaseMapper baseMapper,
        KnowledgeDocumentMapper documentMapper,
        KnowledgeFileMapper fileMapper,
        KnowledgeChunkMapper chunkMapper,
        KnowledgeJobMapper jobMapper,
        KnowledgeJobService jobService,
        KnowledgeStorage storage,
        KnowledgeProperties properties,
        JsonMapper jsonMapper
    ) {
        this.baseMapper = baseMapper;
        this.documentMapper = documentMapper;
        this.fileMapper = fileMapper;
        this.chunkMapper = chunkMapper;
        this.jobMapper = jobMapper;
        this.jobService = jobService;
        this.storage = storage;
        this.properties = properties;
        this.jsonMapper = jsonMapper;
    }

    public List<KnowledgeBaseResponse> list() {
        return list(CurrentUserContext.requireUserId());
    }

    public List<KnowledgeBaseResponse> list(long userId) {
        KnowledgeBaseEntityTableDef t = KnowledgeBaseEntityTableDef.KNOWLEDGE_BASE_ENTITY;
        List<KnowledgeBaseEntity> entities = baseMapper.selectListByQuery(
            QueryWrapper.create().where(t.USER_ID.eq(userId)).orderBy(t.CREATED_AT, false)
        );
        return entities.stream().map(entity -> toResponse(entity, false)).toList();
    }

    @Transactional
    public KnowledgeBaseResponse create(KnowledgeBaseCreateRequest request) {
        long userId = CurrentUserContext.requireUserId();
        String type = request.type() == null ? "" : request.type().trim().toUpperCase(Locale.ROOT);
        if (!"DOCUMENT".equals(type) && !"CODE".equals(type)) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.invalidType");
        }
        KnowledgeBaseEntityTableDef t = KnowledgeBaseEntityTableDef.KNOWLEDGE_BASE_ENTITY;
        long count = baseMapper.selectCountByQuery(QueryWrapper.create().where(t.USER_ID.eq(userId)));
        if (count >= properties.getMaxFilesPerUser()) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.knowledge.limitReached", properties.getMaxFilesPerUser());
        }
        KnowledgeBaseEntity entity = new KnowledgeBaseEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setUserId(userId);
        entity.setName(request.name().trim());
        entity.setDescription(request.description() == null ? "" : request.description().trim());
        entity.setType(type);
        entity.setStatus("EMPTY");
        entity.setIndexMode("LEXICAL_ONLY");
        entity.setEmbeddingModel(null);
        entity.setEmbeddingDim(null);
        entity.setStatsJson("{}");
        entity.setRepoMap(null);
        entity.setErrorMessage(null);
        LocalDateTime now = LocalDateTime.now();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        baseMapper.insert(entity);
        return toResponse(entity, true);
    }

    public KnowledgeBaseResponse getDetail(String id) {
        return getDetail(id, CurrentUserContext.requireUserId());
    }

    public KnowledgeBaseResponse getDetail(String id, long userId) {
        return toResponse(requireOwned(id, userId), true);
    }

    public KnowledgeBaseEntity requireOwned(String id, long userId) {
        if (id == null || id.isBlank()) {
            throw AppException.of(HttpStatus.NOT_FOUND, "error.knowledge.notFound");
        }
        KnowledgeBaseEntity entity = baseMapper.selectOneById(id);
        if (entity == null || entity.getUserId() == null || entity.getUserId() != userId) {
            throw AppException.of(HttpStatus.NOT_FOUND, "error.knowledge.notFound");
        }
        return entity;
    }

    public List<KnowledgeBaseEntity> listOwnedByType(long userId, String type) {
        KnowledgeBaseEntityTableDef t = KnowledgeBaseEntityTableDef.KNOWLEDGE_BASE_ENTITY;
        QueryWrapper query = QueryWrapper.create().where(t.USER_ID.eq(userId));
        if (type != null) {
            query.and(t.TYPE.eq(type));
        }
        return baseMapper.selectListByQuery(query);
    }

    public List<KnowledgeBaseEntity> findByIds(long userId, List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        KnowledgeBaseEntityTableDef t = KnowledgeBaseEntityTableDef.KNOWLEDGE_BASE_ENTITY;
        List<KnowledgeBaseEntity> entities = baseMapper.selectListByQuery(
            QueryWrapper.create().where(t.ID.in(ids)).and(t.USER_ID.eq(userId))
        );
        return entities.stream()
            .filter(e -> "READY".equals(e.getStatus()) || "PARTIAL".equals(e.getStatus()))
            .toList();
    }

    @Transactional
    public void delete(String id) {
        long userId = CurrentUserContext.requireUserId();
        KnowledgeBaseEntity entity = requireOwned(id, userId);
        if ("PROCESSING".equals(entity.getStatus())) {
            throw AppException.of(HttpStatus.CONFLICT, "error.knowledge.processingCannotDelete");
        }
        KnowledgeChunkEntityTableDef ct = KnowledgeChunkEntityTableDef.KNOWLEDGE_CHUNK_ENTITY;
        KnowledgeFileEntityTableDef ft = KnowledgeFileEntityTableDef.KNOWLEDGE_FILE_ENTITY;
        KnowledgeDocumentEntityTableDef dt = KnowledgeDocumentEntityTableDef.KNOWLEDGE_DOCUMENT_ENTITY;
        KnowledgeJobEntityTableDef jt = KnowledgeJobEntityTableDef.KNOWLEDGE_JOB_ENTITY;
        chunkMapper.deleteByQuery(QueryWrapper.create().where(ct.KB_ID.eq(id)));
        fileMapper.deleteByQuery(QueryWrapper.create().where(ft.KB_ID.eq(id)));
        documentMapper.deleteByQuery(QueryWrapper.create().where(dt.KB_ID.eq(id)));
        jobMapper.deleteByQuery(QueryWrapper.create().where(jt.KB_ID.eq(id)));
        baseMapper.deleteById(id);
        storage.deleteKbWorkspace(userId, id);
    }

    public KnowledgeBaseEntity updateStatus(
        String kbId,
        String status,
        String indexMode,
        String embeddingModel,
        Integer embeddingDim,
        KnowledgeStats stats,
        String repoMap,
        String errorMessage
    ) {
        KnowledgeBaseEntity entity = baseMapper.selectOneById(kbId);
        if (entity == null) {
            return null;
        }
        entity.setStatus(status);
        if (indexMode != null) {
            entity.setIndexMode(indexMode);
        }
        if (embeddingModel != null) {
            entity.setEmbeddingModel(embeddingModel);
        }
        if (embeddingDim != null) {
            entity.setEmbeddingDim(embeddingDim);
        }
        if (stats != null) {
            try {
                entity.setStatsJson(jsonMapper.writeValueAsString(stats));
            } catch (RuntimeException ignored) {
                entity.setStatsJson("{}");
            }
        }
        if (repoMap != null) {
            entity.setRepoMap(repoMap);
        }
        entity.setErrorMessage(errorMessage);
        entity.setUpdatedAt(LocalDateTime.now());
        // MyBatis-Flex's update(entity) ignores null fields, which would keep stale error_message
        // values after a successful reindex. The entity was loaded from the database, so writing
        // nulls back only clears fields that are intentionally empty now.
        baseMapper.update(entity, false);
        return entity;
    }

    public KnowledgeStats readStats(KnowledgeBaseEntity entity) {
        if (entity.getStatsJson() == null || entity.getStatsJson().isBlank()) {
            return KnowledgeStats.empty();
        }
        try {
            KnowledgeStats stats = jsonMapper.readValue(entity.getStatsJson(), KnowledgeStats.class);
            if (stats.languages() == null) {
                return new KnowledgeStats(stats.documentCount(), stats.fileCount(), stats.totalBytes(),
                    stats.chunkCount(), stats.embeddedChunkCount(), java.util.Map.of());
            }
            return stats;
        } catch (RuntimeException e) {
            return KnowledgeStats.empty();
        }
    }

    public KnowledgeStats computeStats(String kbId, String type) {
        KnowledgeChunkEntityTableDef ct = KnowledgeChunkEntityTableDef.KNOWLEDGE_CHUNK_ENTITY;
        List<KnowledgeChunkEntity> chunks = chunkMapper.selectListByQuery(
            QueryWrapper.create().where(ct.KB_ID.eq(kbId))
        );
        long chunkCount = chunks.size();
        long embedded = chunks.stream().filter(c -> c.getEmbeddingModel() != null && !c.getEmbeddingModel().isBlank()).count();
        if ("DOCUMENT".equals(type)) {
            KnowledgeDocumentEntityTableDef dt = KnowledgeDocumentEntityTableDef.KNOWLEDGE_DOCUMENT_ENTITY;
            List<KnowledgeDocumentEntity> documents = documentMapper.selectListByQuery(
                QueryWrapper.create().where(dt.KB_ID.eq(kbId))
            );
            long totalBytes = documents.stream().mapToLong(d -> d.getSizeBytes() == null ? 0 : d.getSizeBytes()).sum();
            return new KnowledgeStats(documents.size(), documents.size(), totalBytes, chunkCount, embedded, java.util.Map.of());
        }
        KnowledgeFileEntityTableDef ft = KnowledgeFileEntityTableDef.KNOWLEDGE_FILE_ENTITY;
        List<KnowledgeFileEntity> files = fileMapper.selectListByQuery(
            QueryWrapper.create().where(ft.KB_ID.eq(kbId))
        );
        long totalBytes = files.stream().mapToLong(f -> f.getSizeBytes() == null ? 0 : f.getSizeBytes()).sum();
        java.util.Map<String, Long> languages = new java.util.TreeMap<>();
        for (KnowledgeFileEntity file : files) {
            String language = file.getLanguage() == null ? "unknown" : file.getLanguage();
            languages.merge(language, 1L, Long::sum);
        }
        return new KnowledgeStats(0, files.size(), totalBytes, chunkCount, embedded, languages);
    }

    public KnowledgeBaseResponse toResponse(KnowledgeBaseEntity entity, boolean detail) {
        KnowledgeJobEntity latest = jobService.latest(entity.getId());
        KnowledgeJobResponse latestJob = latest == null ? null : jobService.toResponse(latest);
        List<KnowledgeFileResponse> files = List.of();
        List<KnowledgeDocumentResponse> documents = List.of();
        if (detail) {
            KnowledgeFileEntityTableDef ft = KnowledgeFileEntityTableDef.KNOWLEDGE_FILE_ENTITY;
            List<KnowledgeFileEntity> fileEntities = fileMapper.selectListByQuery(
                QueryWrapper.create().where(ft.KB_ID.eq(entity.getId())).orderBy(ft.PATH, true)
            );
            files = fileEntities.stream().map(f -> new KnowledgeFileResponse(
                f.getPath(),
                f.getLanguage(),
                f.getSizeBytes() == null ? 0 : f.getSizeBytes(),
                f.getLineCount() == null ? 0 : f.getLineCount(),
                Boolean.TRUE.equals(f.getIsIndexed())
            )).toList();
            KnowledgeDocumentEntityTableDef dt = KnowledgeDocumentEntityTableDef.KNOWLEDGE_DOCUMENT_ENTITY;
            List<KnowledgeDocumentEntity> docs = documentMapper.selectListByQuery(
                QueryWrapper.create().where(dt.KB_ID.eq(entity.getId())).orderBy(dt.CREATED_AT, true)
            );
            documents = docs.stream().map(d -> new KnowledgeDocumentResponse(
                d.getId(), d.getFilename(), d.getStatus(), d.getErrorMessage()
            )).toList();
        }
        return new KnowledgeBaseResponse(
            entity.getId(),
            entity.getName(),
            entity.getDescription() == null ? "" : entity.getDescription(),
            entity.getType(),
            entity.getStatus(),
            entity.getIndexMode(),
            entity.getEmbeddingModel(),
            entity.getEmbeddingDim(),
            readStats(entity),
            entity.getErrorMessage(),
            entity.getCreatedAt(),
            entity.getUpdatedAt(),
            latestJob,
            files,
            documents
        );
    }
}
