package com.smartresume.system.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.update")
public record UpdateProperties(
    String githubRepo,
    String githubToken,
    String apiBaseUrl,
    String stateDir,
    long cacheMinutes,
    long timeoutSeconds,
    String updaterEnabled
) {

    public UpdateProperties {
        githubRepo = defaultIfBlank(githubRepo, "OrtonY/smart-resume");
        githubToken = githubToken == null ? "" : githubToken.trim();
        apiBaseUrl = stripTrailingSlash(defaultIfBlank(apiBaseUrl, "https://api.github.com"));
        stateDir = defaultIfBlank(stateDir, "./update-state");
        cacheMinutes = cacheMinutes <= 0 ? 10 : cacheMinutes;
        timeoutSeconds = timeoutSeconds <= 0 ? 5 : timeoutSeconds;
        updaterEnabled = updaterEnabled == null ? "" : updaterEnabled.trim();
    }

    private static String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static String stripTrailingSlash(String value) {
        String normalized = value.trim();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }
}
