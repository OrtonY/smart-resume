package com.smartresume.knowledge.service;

import com.mybatisflex.core.query.QueryWrapper;
import com.smartresume.common.exception.AppException;
import com.smartresume.knowledge.domain.KnowledgeJobEntity;
import com.smartresume.knowledge.domain.table.KnowledgeJobEntityTableDef;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeJobResponse;
import com.smartresume.knowledge.mapper.KnowledgeJobMapper;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class KnowledgeJobService {

    private final KnowledgeJobMapper jobMapper;

    public KnowledgeJobService(KnowledgeJobMapper jobMapper) {
        this.jobMapper = jobMapper;
    }

    public KnowledgeJobEntity create(String kbId, long userId, String jobType, int totalFiles) {
        KnowledgeJobEntity job = new KnowledgeJobEntity();
        job.setId(UUID.randomUUID().toString());
        job.setKbId(kbId);
        job.setUserId(userId);
        job.setJobType(jobType);
        job.setStatus("PENDING");
        job.setProgress(0);
        job.setProcessedFiles(0);
        job.setTotalFiles(totalFiles);
        job.setMessage(null);
        job.setCreatedAt(LocalDateTime.now());
        jobMapper.insert(job);
        return job;
    }

    public KnowledgeJobEntity requireOwned(String kbId, String jobId, long userId) {
        KnowledgeJobEntity job = jobMapper.selectOneById(jobId);
        if (job == null || !kbId.equals(job.getKbId()) || !Long.valueOf(userId).equals(job.getUserId())) {
            throw AppException.of(HttpStatus.NOT_FOUND, "error.knowledge.jobNotFound");
        }
        return job;
    }

    public KnowledgeJobEntity latest(String kbId) {
        KnowledgeJobEntityTableDef t = KnowledgeJobEntityTableDef.KNOWLEDGE_JOB_ENTITY;
        List<KnowledgeJobEntity> jobs = jobMapper.selectListByQuery(
            QueryWrapper.create().where(t.KB_ID.eq(kbId)).orderBy(t.CREATED_AT, false)
        );
        return jobs.stream().findFirst().orElse(null);
    }

    public void markRunning(String jobId) {
        KnowledgeJobEntity job = jobMapper.selectOneById(jobId);
        if (job == null) {
            return;
        }
        job.setStatus("RUNNING");
        job.setProgress(Math.max(1, job.getProgress() == null ? 0 : job.getProgress()));
        job.setStartedAt(LocalDateTime.now());
        job.setMessage(null);
        jobMapper.update(job);
    }

    public void updateProgress(String jobId, int progress, int processedFiles, String message) {
        KnowledgeJobEntity job = jobMapper.selectOneById(jobId);
        if (job == null) {
            return;
        }
        job.setProgress(Math.max(0, Math.min(100, progress)));
        job.setProcessedFiles(Math.max(0, processedFiles));
        if (message != null) {
            job.setMessage(message.length() > 2000 ? message.substring(0, 2000) : message);
        }
        jobMapper.update(job);
    }

    public void updateTotalFiles(String jobId, int totalFiles) {
        KnowledgeJobEntity job = jobMapper.selectOneById(jobId);
        if (job == null) {
            return;
        }
        job.setTotalFiles(Math.max(0, totalFiles));
        jobMapper.update(job);
    }

    public void markSuccess(String jobId, String message) {
        KnowledgeJobEntity job = jobMapper.selectOneById(jobId);
        if (job == null) {
            return;
        }
        job.setStatus("SUCCESS");
        job.setProgress(100);
        job.setProcessedFiles(job.getTotalFiles() == null ? 0 : job.getTotalFiles());
        job.setMessage(truncate(message));
        job.setFinishedAt(LocalDateTime.now());
        jobMapper.update(job);
    }

    public void markFailed(String jobId, String message) {
        KnowledgeJobEntity job = jobMapper.selectOneById(jobId);
        if (job == null) {
            return;
        }
        job.setStatus("FAILED");
        job.setMessage(truncate(message));
        job.setFinishedAt(LocalDateTime.now());
        jobMapper.update(job);
    }

    public KnowledgeJobResponse toResponse(KnowledgeJobEntity job) {
        if (job == null) {
            return null;
        }
        return new KnowledgeJobResponse(
            job.getId(),
            job.getKbId(),
            job.getJobType(),
            job.getStatus(),
            job.getProgress() == null ? 0 : job.getProgress(),
            job.getProcessedFiles() == null ? 0 : job.getProcessedFiles(),
            job.getTotalFiles() == null ? 0 : job.getTotalFiles(),
            job.getMessage(),
            job.getCreatedAt(),
            job.getStartedAt(),
            job.getFinishedAt()
        );
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() > 2000 ? value.substring(0, 2000) : value;
    }
}
