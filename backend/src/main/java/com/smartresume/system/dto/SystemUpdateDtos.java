package com.smartresume.system.dto;

import jakarta.validation.constraints.NotBlank;

public final class SystemUpdateDtos {

    private SystemUpdateDtos() {
    }

    public record VersionResponse(String version, String buildTime, String artifact) {
    }

    public record UpdateCheckResponse(
        String currentVersion,
        String latestVersion,
        boolean updateAvailable,
        String releaseName,
        String releaseNotes,
        String releaseUrl,
        String publishedAt,
        String checkedAt,
        boolean cached,
        String mode
    ) {
    }

    public record UpdateRequest(
        @NotBlank(message = "{validation.update.versionRequired}")
        String version
    ) {
    }

    public record UpdateRequestResponse(String mode, String version, String command, String requestId) {
    }

    public record UpdateStatusResponse(
        String mode,
        boolean pending,
        String state,
        String targetVersion,
        String previousVersion,
        String message,
        String startedAt,
        String finishedAt,
        String requestId
    ) {
    }
}
