package com.smartresume.resume.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import com.smartresume.template.dto.TemplateCatalogDtos.TemplateCatalogResponse;

public final class ResumeDtos {

    private ResumeDtos() {
    }

    public record ResumeSummaryResponse(
        String id,
        String title,
        String templateKey,
        boolean deleted,
        LocalDateTime updatedAt
    ) {
    }

    public record ResumePageResponse(
        List<ResumeSummaryResponse> items,
        long total,
        int page,
        int pageSize,
        int totalPages
    ) {
    }

    public record ResumeDetailResponse(
        String id,
        String title,
        String templateKey,
        ResumeContentPayload content,
        ResumeLayoutPayload layout,
        LocalDateTime updatedAt,
        LocalDateTime deletedAt,
        TemplateCatalogResponse resolvedTemplate
    ) {
    }

    public record ResumeVersionSummaryResponse(
        String id,
        String resumeId,
        int versionNumber,
        String title,
        String templateKey,
        LocalDateTime createdAt,
        List<ResumeSnapshotShareLinkResponse> shareLinks
    ) {
        public ResumeVersionSummaryResponse(
            String id,
            String resumeId,
            int versionNumber,
            String title,
            String templateKey,
            LocalDateTime createdAt
        ) {
            this(id, resumeId, versionNumber, title, templateKey, createdAt, List.of());
        }
    }

    public record ResumeVersionDetailResponse(
        String id,
        String resumeId,
        int versionNumber,
        LocalDateTime createdAt,
        ResumeDetailResponse snapshot,
        List<ResumeSnapshotShareLinkResponse> shareLinks
    ) {
        public ResumeVersionDetailResponse(
            String id,
            String resumeId,
            int versionNumber,
            LocalDateTime createdAt,
            ResumeDetailResponse snapshot
        ) {
            this(id, resumeId, versionNumber, createdAt, snapshot, List.of());
        }
    }

    public record ResumeSnapshotShareLinkResponse(
        String title,
        String shareCode,
        String sharePath,
        boolean active,
        boolean invalid,
        LocalDateTime createdAt
    ) {
    }

    public record ResumeCreateRequest(
        @NotBlank(message = "{validation.resume.titleRequired}")
        String title,
        @NotBlank(message = "{validation.resume.templateKeyRequired}")
        String templateKey
    ) {
    }

    public record ResumeCopyRequest(
        @NotBlank(message = "{validation.resume.titleRequired}")
        String title
    ) {
    }

    public record ResumeUpdateRequest(
        @NotBlank(message = "{validation.resume.titleRequired}")
        String title,
        @NotBlank(message = "{validation.resume.templateKeyRequired}")
        String templateKey,
        @NotNull(message = "{validation.resume.contentRequired}")
        @Valid
        ResumeContentPayload content,
        @NotNull(message = "{validation.resume.layoutRequired}")
        @Valid
        ResumeLayoutPayload layout
    ) {
    }

    public record ResumeContentPayload(
        @Valid PersonalInfo personalInfo,
        String personalSummary,
        List<@Valid EducationItem> education,
        List<@Valid WorkExperienceItem> workExperience,
        List<@Valid ProjectExperienceItem> projectExperience,
        List<@Valid SkillItem> skills,
        List<@Valid HonorItem> honors,
        List<@Valid CertificateItem> certificates
    ) {
    }

    public record ResumeLayoutPayload(
        List<@NotBlank(message = "{validation.resume.sectionKeyRequired}") String> sectionOrder,
        List<@NotBlank(message = "{validation.resume.hiddenSectionKeyRequired}") String> hiddenSections,
        @Valid @JsonInclude(JsonInclude.Include.NON_NULL) WorkLayout workExperience,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) Map<@Pattern(regexp = "personalInfo|summary|education|projectExperience|skills|honors|certificates") String, @NotNull @Valid WorkLayout> sectionRules
    ) {
        public ResumeLayoutPayload(List<String> sectionOrder, List<String> hiddenSections, WorkLayout workExperience) {
            this(sectionOrder, hiddenSections, workExperience, null);
        }

        public ResumeLayoutPayload(List<String> sectionOrder, List<String> hiddenSections) {
            this(sectionOrder, hiddenSections, null, null);
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record WorkLayout(
        @Pattern(regexp = "right|below") String datePosition,
        @Min(0) @Max(32) Integer bodyGap,
        @Min(0) @Max(32) Integer entryGap,
        @Pattern(regexp = "start|center|end") String align
    ) {
        public WorkLayout(String datePosition, Integer bodyGap, Integer entryGap) {
            this(datePosition, bodyGap, entryGap, null);
        }
    }

    public record PersonalInfo(
        String fullName,
        String headline,
        String phone,
        String email,
        String city,
        String website,
        String expectedSalary,
        String age,
        String avatar
    ) {
    }

    public record EducationItem(
        String school,
        String degree,
        String major,
        String startDate,
        String endDate,
        String description
    ) {
    }

    public record WorkExperienceItem(
        String company,
        String role,
        String startDate,
        String endDate,
        String description
    ) {
    }

    public record ProjectExperienceItem(
        String name,
        String role,
        String startDate,
        String endDate,
        String description
    ) {
    }

    public record SkillItem(String name, String level) {
    }

    public record HonorItem(String title, String issuer, String awardedAt, String description) {
    }

    public record CertificateItem(String name, String issuer, String issuedAt, String credentialId) {
    }
}
