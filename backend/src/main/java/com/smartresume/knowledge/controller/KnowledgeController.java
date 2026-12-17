package com.smartresume.knowledge.controller;

import com.smartresume.common.api.ApiResponse;
import com.smartresume.common.security.CurrentUserContext;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeBaseCreateRequest;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeBaseResponse;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeDocumentContentResponse;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeFileContentResponse;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeJobResponse;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeSearchRequest;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeSearchResponse;
import com.smartresume.knowledge.dto.KnowledgeDtos.KnowledgeUploadResponse;
import com.smartresume.knowledge.service.KnowledgeBaseService;
import com.smartresume.knowledge.service.KnowledgeContentService;
import com.smartresume.knowledge.service.KnowledgeJobService;
import com.smartresume.knowledge.service.KnowledgeRetrievalService;
import com.smartresume.knowledge.service.KnowledgeUploadService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/knowledge-bases")
public class KnowledgeController {

    private final KnowledgeBaseService knowledgeBaseService;
    private final KnowledgeUploadService knowledgeUploadService;
    private final KnowledgeJobService knowledgeJobService;
    private final KnowledgeRetrievalService knowledgeRetrievalService;
    private final KnowledgeContentService knowledgeContentService;

    public KnowledgeController(
        KnowledgeBaseService knowledgeBaseService,
        KnowledgeUploadService knowledgeUploadService,
        KnowledgeJobService knowledgeJobService,
        KnowledgeRetrievalService knowledgeRetrievalService,
        KnowledgeContentService knowledgeContentService
    ) {
        this.knowledgeBaseService = knowledgeBaseService;
        this.knowledgeUploadService = knowledgeUploadService;
        this.knowledgeJobService = knowledgeJobService;
        this.knowledgeRetrievalService = knowledgeRetrievalService;
        this.knowledgeContentService = knowledgeContentService;
    }

    @GetMapping
    public ApiResponse<List<KnowledgeBaseResponse>> list() {
        return ApiResponse.success(knowledgeBaseService.list());
    }

    @PostMapping
    public ApiResponse<KnowledgeBaseResponse> create(@Valid @RequestBody KnowledgeBaseCreateRequest request) {
        return ApiResponse.success(knowledgeBaseService.create(request), "Knowledge base created");
    }

    @GetMapping("/{id}")
    public ApiResponse<KnowledgeBaseResponse> detail(@PathVariable String id) {
        return ApiResponse.success(knowledgeBaseService.getDetail(id));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id) {
        knowledgeBaseService.delete(id);
        return ApiResponse.success(null, "Knowledge base deleted");
    }

    @PostMapping(value = "/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<KnowledgeUploadResponse> uploadDocuments(
        @PathVariable String id,
        @RequestParam("files") List<MultipartFile> files
    ) {
        return ApiResponse.success(knowledgeUploadService.uploadDocuments(id, files), "Documents accepted");
    }

    @PostMapping(value = "/{id}/repository", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<KnowledgeUploadResponse> uploadRepository(
        @PathVariable String id,
        @RequestParam("file") MultipartFile file
    ) {
        return ApiResponse.success(knowledgeUploadService.uploadRepository(id, file), "Repository accepted");
    }

    @PostMapping("/{id}/reindex")
    public ApiResponse<KnowledgeUploadResponse> reindex(@PathVariable String id) {
        return ApiResponse.success(knowledgeUploadService.reindex(id), "Reindex started");
    }

    @GetMapping("/{id}/files/content")
    public ApiResponse<KnowledgeFileContentResponse> fileContent(
        @PathVariable String id,
        @RequestParam("path") String path
    ) {
        return ApiResponse.success(knowledgeContentService.readRepositoryFile(id, path));
    }

    @GetMapping("/{id}/documents/{documentId}/content")
    public ApiResponse<KnowledgeDocumentContentResponse> documentContent(
        @PathVariable String id,
        @PathVariable String documentId
    ) {
        return ApiResponse.success(knowledgeContentService.readDocumentContent(id, documentId));
    }

    @GetMapping("/{id}/jobs/{jobId}")
    public ApiResponse<KnowledgeJobResponse> job(@PathVariable String id, @PathVariable String jobId) {
        long userId = CurrentUserContext.requireUserId();
        return ApiResponse.success(knowledgeJobService.toResponse(knowledgeJobService.requireOwned(id, jobId, userId)));
    }

    @PostMapping("/search")
    public ApiResponse<KnowledgeSearchResponse> search(@Valid @RequestBody KnowledgeSearchRequest request) {
        return ApiResponse.success(knowledgeRetrievalService.searchForCurrentUser(request));
    }
}
