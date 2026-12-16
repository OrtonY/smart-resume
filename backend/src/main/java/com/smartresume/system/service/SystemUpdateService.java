package com.smartresume.system.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.smartresume.common.exception.AppException;
import com.smartresume.common.security.CurrentUserContext;
import com.smartresume.system.config.UpdateProperties;
import com.smartresume.system.dto.SystemUpdateDtos.UpdateCheckResponse;
import com.smartresume.system.dto.SystemUpdateDtos.UpdateRequest;
import com.smartresume.system.dto.SystemUpdateDtos.UpdateRequestResponse;
import com.smartresume.system.dto.SystemUpdateDtos.UpdateStatusResponse;
import com.smartresume.system.dto.SystemUpdateDtos.VersionResponse;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class SystemUpdateService {

    public static final String MODE_MANUAL = "manual";
    public static final String MODE_UPDATER = "updater";

    private static final String STATUS_FILE = "status.json";
    private static final String REQUEST_FILE = "request.json";
    private static final String UPDATER_MARKER = "updater.installed";
    private static final String STATE_IDLE = "idle";

    private static final String RELEASE_PAGE_ACCEPT = "text/html,application/xhtml+xml";
    private static final String USER_AGENT = "smart-resume-updater";
    private static final String RELEASES_TAG_SEGMENT = "/releases/tag/";
    private static final Set<Integer> REDIRECT_STATUSES = Set.of(301, 302, 303, 307, 308);
    private static final Duration DEFAULT_RATE_LIMIT_BACKOFF = Duration.ofSeconds(60);

    private static final Logger log = LoggerFactory.getLogger(SystemUpdateService.class);

    private final UpdateProperties properties;
    private final UpdateVersionProvider versionProvider;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    private volatile CachedCheck cachedCheck;
    private volatile Instant rateLimitedUntil;

    @Autowired
    public SystemUpdateService(
        UpdateProperties properties,
        UpdateVersionProvider versionProvider
    ) {
        this(
            properties,
            versionProvider,
            HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(properties.timeoutSeconds()))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build(),
            new ObjectMapper(),
            Clock.systemUTC()
        );
    }

    SystemUpdateService(
        UpdateProperties properties,
        UpdateVersionProvider versionProvider,
        HttpClient httpClient,
        ObjectMapper objectMapper,
        Clock clock
    ) {
        this.properties = properties;
        this.versionProvider = versionProvider;
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public VersionResponse getVersion() {
        return versionProvider.current();
    }

    public UpdateCheckResponse check(boolean force) {
        CurrentUserContext.requireAdmin();
        return checkInternal(force);
    }

    public UpdateRequestResponse requestUpdate(UpdateRequest request) {
        CurrentUserContext.requireAdmin();
        String version = request == null || request.version() == null ? null : request.version().trim();
        if (!UpdateVersionComparator.isValidRequestTag(version)) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.update.invalidVersion");
        }

        UpdateCheckResponse latest = checkInternal(false);
        if (!version.equals(latest.latestVersion())) {
            throw AppException.of(HttpStatus.BAD_REQUEST, "error.update.versionNotLatest", latest.latestVersion());
        }

        String mode = resolveMode();
        if (MODE_MANUAL.equals(mode)) {
            return manualResponse(version);
        }

        String requestId = UUID.randomUUID().toString();
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        String requestedBy = CurrentUserContext.require().username();
        ObjectNode payload = objectMapper.createObjectNode();
        payload.put("requestId", requestId);
        payload.put("version", version);
        payload.put("requestedAt", DateTimeFormatter.ISO_INSTANT.format(now));
        payload.put("requestedBy", requestedBy);

        try {
            writeJsonAtomically(stateDir().resolve(REQUEST_FILE), payload);
        } catch (IOException exception) {
            log.warn("Failed to persist update request in {}: {}", stateDir(), exception.getMessage());
            return manualResponse(version);
        }
        return new UpdateRequestResponse(MODE_UPDATER, version, null, requestId);
    }

    public UpdateStatusResponse getStatus() {
        CurrentUserContext.requireAdmin();
        String mode = resolveMode();
        Path stateDir = stateDir();
        JsonNode statusNode = readJsonIfExists(stateDir.resolve(STATUS_FILE));
        JsonNode requestNode = readJsonIfExists(stateDir.resolve(REQUEST_FILE));

        String state = STATE_IDLE;
        String targetVersion = null;
        String previousVersion = null;
        String message = null;
        String startedAt = null;
        String finishedAt = null;
        String requestId = null;
        if (statusNode != null) {
            state = textValue(statusNode, "state", STATE_IDLE);
            if (state == null || state.isBlank()) {
                state = STATE_IDLE;
            }
            targetVersion = textValue(statusNode, "targetVersion", null);
            previousVersion = textValue(statusNode, "previousVersion", null);
            message = textValue(statusNode, "message", null);
            startedAt = textValue(statusNode, "startedAt", null);
            finishedAt = textValue(statusNode, "finishedAt", null);
            requestId = textValue(statusNode, "requestId", null);
        }
        if ((requestId == null || requestId.isBlank()) && requestNode != null) {
            requestId = textValue(requestNode, "requestId", null);
        }
        return new UpdateStatusResponse(
            mode,
            requestNode != null,
            state,
            targetVersion,
            previousVersion,
            message,
            startedAt,
            finishedAt,
            requestId
        );
    }

    String resolveMode() {
        String override = properties.updaterEnabled();
        boolean overridePresent = override != null && !override.isBlank();
        if (overridePresent && !isTruthy(override)) {
            return MODE_MANUAL;
        }
        Path stateDir = stateDir();
        if (!Files.isDirectory(stateDir) || !Files.isWritable(stateDir)) {
            return MODE_MANUAL;
        }
        if (overridePresent) {
            return MODE_UPDATER;
        }
        return Files.isRegularFile(stateDir.resolve(UPDATER_MARKER)) ? MODE_UPDATER : MODE_MANUAL;
    }

    private UpdateCheckResponse checkInternal(boolean force) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        Instant limitedUntil = rateLimitedUntil;
        if (limitedUntil != null && now.isBefore(limitedUntil)) {
            return cachedDuringRateLimit();
        }

        CachedCheck cached = cachedCheck;
        if (!force && cached != null && now.isBefore(cached.expiresAt())) {
            return copyWith(cached.response(), true, resolveMode());
        }

        LatestRelease release = fetchLatestRelease(now);
        if (release == null) {
            return cachedDuringRateLimit();
        }
        rateLimitedUntil = null;

        VersionResponse current = versionProvider.current();
        boolean updateAvailable = UpdateVersionComparator.isUpdateAvailable(current.version(), release.tagName());
        UpdateCheckResponse response = new UpdateCheckResponse(
            current.version(),
            release.tagName(),
            updateAvailable,
            release.name(),
            release.notes(),
            release.htmlUrl(),
            release.publishedAt(),
            DateTimeFormatter.ISO_INSTANT.format(now),
            false,
            resolveMode()
        );
        Duration ttl = Duration.ofMinutes(properties.cacheMinutes());
        cachedCheck = new CachedCheck(response, now.plus(ttl));
        return response;
    }

    private UpdateCheckResponse cachedDuringRateLimit() {
        CachedCheck cached = cachedCheck;
        if (cached != null) {
            return copyWith(cached.response(), true, resolveMode());
        }
        throw AppException.of(HttpStatus.TOO_MANY_REQUESTS, "error.update.rateLimited");
    }

    private UpdateCheckResponse copyWith(UpdateCheckResponse response, boolean cached, String mode) {
        return new UpdateCheckResponse(
            response.currentVersion(),
            response.latestVersion(),
            response.updateAvailable(),
            response.releaseName(),
            response.releaseNotes(),
            response.releaseUrl(),
            response.publishedAt(),
            response.checkedAt(),
            cached,
            mode
        );
    }

    private LatestRelease fetchLatestRelease(Instant now) {
        String releasesPath = "/" + properties.githubRepo() + "/releases/latest";
        String url = properties.webBaseUrl() + releasesPath;
        HttpRequest httpRequest;
        try {
            httpRequest = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(properties.timeoutSeconds()))
                .header("Accept", RELEASE_PAGE_ACCEPT)
                .header("User-Agent", USER_AGENT)
                .GET()
                .build();
        } catch (IllegalArgumentException exception) {
            log.warn("Invalid GitHub release url {}: {}", url, exception.getMessage());
            throw AppException.of(HttpStatus.BAD_GATEWAY, "error.update.fetchFailed");
        }

        HttpResponse<String> response;
        try {
            response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            log.warn("Interrupted while checking GitHub release: {}", url);
            throw AppException.of(HttpStatus.BAD_GATEWAY, "error.update.fetchFailed");
        } catch (IOException exception) {
            log.warn("Failed to check GitHub release from {}: {}", url, exception.getMessage());
            throw AppException.of(HttpStatus.BAD_GATEWAY, "error.update.fetchFailed");
        }

        int status = response.statusCode();
        String body = response.body() == null ? "" : response.body();
        if (status == 429 || (status == 403 && isRateLimited(response, body))) {
            rateLimitedUntil = resolveRateLimitedUntil(response, now);
            log.warn("GitHub release check rate limited until {} (status {})", rateLimitedUntil, status);
            return null;
        }
        if (status == 403) {
            log.warn("GitHub release check rejected with status {}: {}", status, truncate(body));
            throw AppException.of(HttpStatus.BAD_GATEWAY, "error.update.fetchFailed");
        }
        if (status == 404) {
            throw AppException.of(HttpStatus.NOT_FOUND, "error.update.releaseNotFound");
        }
        if (status != 200 && !REDIRECT_STATUSES.contains(status)) {
            log.warn("Unexpected GitHub release status {}: {}", status, truncate(body));
            throw AppException.of(HttpStatus.BAD_GATEWAY, "error.update.fetchFailed");
        }

        String location = response.headers().firstValue("Location").orElse(null);
        String tagName = extractTagName(location);
        if (tagName == null || !UpdateVersionComparator.isParsable(tagName)) {
            log.warn("GitHub release redirect has unsupported Location: {}", location);
            throw AppException.of(HttpStatus.BAD_GATEWAY, "error.update.invalidResponse");
        }
        tagName = tagName.trim();
        return new LatestRelease(
            tagName,
            null,
            null,
            properties.webBaseUrl() + "/" + properties.githubRepo() + "/releases/tag/" + tagName,
            null
        );
    }

    private String extractTagName(String location) {
        if (location == null || location.isBlank()) {
            return null;
        }
        String path;
        try {
            path = URI.create(location.trim()).getPath();
        } catch (IllegalArgumentException exception) {
            return null;
        }
        if (path == null) {
            return null;
        }
        int segmentIndex = path.lastIndexOf(RELEASES_TAG_SEGMENT);
        if (segmentIndex < 0) {
            return null;
        }
        String remainder = path.substring(segmentIndex + RELEASES_TAG_SEGMENT.length());
        while (remainder.endsWith("/")) {
            remainder = remainder.substring(0, remainder.length() - 1);
        }
        if (remainder.isEmpty() || remainder.contains("/")) {
            return null;
        }
        return remainder;
    }

    private boolean isRateLimited(HttpResponse<String> response, String body) {
        String remaining = response.headers().firstValue("x-ratelimit-remaining").orElse("");
        if ("0".equals(remaining.trim())) {
            return true;
        }
        if (response.headers().firstValue("Retry-After").isPresent()
            || response.headers().firstValue("x-ratelimit-reset").isPresent()) {
            return true;
        }
        String lowerBody = body == null ? "" : body.toLowerCase(Locale.ROOT);
        return lowerBody.contains("rate limit")
            || lowerBody.contains("rate_limit")
            || lowerBody.contains("rate-limit");
    }

    private Instant resolveRateLimitedUntil(HttpResponse<String> response, Instant now) {
        String retryAfter = response.headers().firstValue("Retry-After").orElse(null);
        if (retryAfter != null) {
            Instant parsed = parseRetryAfter(retryAfter, now);
            if (parsed != null) {
                return parsed;
            }
        }
        String reset = response.headers().firstValue("x-ratelimit-reset").orElse(null);
        if (reset != null) {
            try {
                return Instant.ofEpochSecond(Long.parseLong(reset.trim()));
            } catch (NumberFormatException ignored) {
                // Fall through to the default backoff when the reset header is malformed.
            }
        }
        return now.plus(DEFAULT_RATE_LIMIT_BACKOFF);
    }

    private Instant parseRetryAfter(String value, Instant now) {
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            long seconds = Long.parseLong(trimmed);
            return seconds >= 0 ? now.plusSeconds(seconds) : null;
        } catch (NumberFormatException ignored) {
            // Retry-After may also be an HTTP-date.
        }
        try {
            return ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    private UpdateRequestResponse manualResponse(String version) {
        return new UpdateRequestResponse(MODE_MANUAL, version, "./update.sh " + version, null);
    }

    private Path stateDir() {
        return Path.of(properties.stateDir());
    }

    private void writeJsonAtomically(Path target, JsonNode node) throws IOException {
        Path directory = target.getParent();
        if (directory == null || !Files.isDirectory(directory) || !Files.isWritable(directory)) {
            throw new IOException("State directory is not writable");
        }
        Path tempFile = Files.createTempFile(directory, target.getFileName().toString(), ".tmp");
        try {
            Files.writeString(tempFile, objectMapper.writeValueAsString(node), StandardCharsets.UTF_8);
            try {
                Files.setPosixFilePermissions(tempFile, PosixFilePermissions.fromString("rw-r--r--"));
            } catch (UnsupportedOperationException | IOException ignored) {
                // POSIX permissions are best effort; Windows and non-POSIX file systems ignore them.
            }
            try {
                Files.move(tempFile, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tempFile);
        }
    }

    private JsonNode readJsonIfExists(Path path) {
        if (!Files.isRegularFile(path)) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(Files.readString(path, StandardCharsets.UTF_8));
            return node != null && node.isObject() ? node : null;
        } catch (IOException exception) {
            log.warn("Unable to read update state file {}: {}", path, exception.getMessage());
            return null;
        }
    }

    private String textValue(JsonNode node, String field, String fallback) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return fallback;
        }
        String text = value.asText();
        return text == null ? fallback : text;
    }

    private boolean isTruthy(String value) {
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return "true".equals(normalized) || "1".equals(normalized) || "yes".equals(normalized) || "on".equals(normalized);
    }

    private String truncate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 300 ? value : value.substring(0, 300);
    }

    private record LatestRelease(String tagName, String name, String notes, String htmlUrl, String publishedAt) {
    }

    private record CachedCheck(UpdateCheckResponse response, Instant expiresAt) {
    }
}
