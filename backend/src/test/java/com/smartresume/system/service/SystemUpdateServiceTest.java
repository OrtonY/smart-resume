package com.smartresume.system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartresume.common.exception.AppException;
import com.smartresume.common.security.CurrentUserContext;
import com.smartresume.system.config.UpdateProperties;
import com.smartresume.system.dto.SystemUpdateDtos.UpdateCheckResponse;
import com.smartresume.system.dto.SystemUpdateDtos.UpdateRequest;
import com.smartresume.system.dto.SystemUpdateDtos.UpdateRequestResponse;
import com.smartresume.system.dto.SystemUpdateDtos.UpdateStatusResponse;
import com.smartresume.system.dto.SystemUpdateDtos.VersionResponse;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;

class SystemUpdateServiceTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Instant FIXED_NOW = Instant.parse("2026-12-16T10:00:00Z");
    private static final String RELEASE_TAG_PATH = "/OrtonY/smart-resume/releases/tag/v1.4.0";

    @TempDir
    Path tempDir;

    private HttpServer server;
    private final AtomicInteger requestCount = new AtomicInteger();
    private final AtomicInteger responseStatus = new AtomicInteger(302);
    private final AtomicReference<String> responseBody = new AtomicReference<>("");
    private final AtomicReference<Map<String, String>> responseHeaders = new AtomicReference<>(Map.of());
    private final AtomicReference<String> lastAuthorization = new AtomicReference<>();
    private final AtomicReference<String> lastAccept = new AtomicReference<>();
    private final AtomicReference<String> lastUserAgent = new AtomicReference<>();
    private final AtomicReference<String> lastMethod = new AtomicReference<>();
    private final AtomicReference<String> lastPath = new AtomicReference<>();

    private UpdateVersionProvider versionProvider;
    private Path stateDir;
    private HttpClient httpClient;
    private String baseUrl;

    @BeforeEach
    void setUp() throws IOException {
        stateDir = tempDir.resolve("update-state");
        versionProvider = mock(UpdateVersionProvider.class);
        when(versionProvider.current()).thenReturn(new VersionResponse("v1.3.4", "2026-12-01T00:00:00Z", "backend"));
        httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
        CurrentUserContext.set(new CurrentUserContext.AuthenticatedUser(1L, "admin", true));

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requestCount.incrementAndGet();
            lastAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastAccept.set(exchange.getRequestHeaders().getFirst("Accept"));
            lastUserAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
            lastMethod.set(exchange.getRequestMethod());
            lastPath.set(exchange.getRequestURI().getPath());
            responseHeaders.get().forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
            int status = responseStatus.get();
            byte[] bytes = responseBody.get().getBytes(StandardCharsets.UTF_8);
            if (bytes.length == 0) {
                exchange.sendResponseHeaders(status, -1);
            } else {
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        respondRedirect(302, "https://github.com" + RELEASE_TAG_PATH);
    }

    @AfterEach
    void tearDown() {
        CurrentUserContext.clear();
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void propertiesApplyDefaults() {
        UpdateProperties defaults = new UpdateProperties(null, " ", null, 0, 0, null);
        assertThat(defaults.githubRepo()).isEqualTo("OrtonY/smart-resume");
        assertThat(defaults.webBaseUrl()).isEqualTo("https://github.com");
        assertThat(defaults.stateDir()).isEqualTo("./update-state");
        assertThat(defaults.cacheMinutes()).isEqualTo(10);
        assertThat(defaults.timeoutSeconds()).isEqualTo(5);
        assertThat(defaults.updaterEnabled()).isEmpty();

        UpdateProperties custom = new UpdateProperties("owner/repo", " https://example.com/// ", "/state", 5, 3, " true ");
        assertThat(custom.githubRepo()).isEqualTo("owner/repo");
        assertThat(custom.webBaseUrl()).isEqualTo("https://example.com");
        assertThat(custom.updaterEnabled()).isEqualTo("true");
    }

    @Test
    void checkReturnsUpdateDetailsFromRedirectLocation() {
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateCheckResponse result = service.check(false);

        assertThat(result.currentVersion()).isEqualTo("v1.3.4");
        assertThat(result.latestVersion()).isEqualTo("v1.4.0");
        assertThat(result.updateAvailable()).isTrue();
        assertThat(result.releaseName()).isNull();
        assertThat(result.releaseNotes()).isNull();
        assertThat(result.releaseUrl()).isEqualTo(baseUrl + RELEASE_TAG_PATH);
        assertThat(result.publishedAt()).isNull();
        assertThat(result.checkedAt()).isEqualTo("2026-12-16T10:00:00Z");
        assertThat(result.cached()).isFalse();
        assertThat(result.mode()).isEqualTo("manual");
        assertThat(requestCount.get()).isEqualTo(1);
        assertThat(lastMethod.get()).isEqualTo("GET");
        assertThat(lastPath.get()).isEqualTo("/OrtonY/smart-resume/releases/latest");
        assertThat(lastAccept.get()).isEqualTo("text/html,application/xhtml+xml");
        assertThat(lastUserAgent.get()).isEqualTo("smart-resume-updater");
        assertThat(lastAuthorization.get()).isNull();
    }

    @Test
    void checkReportsUpToDateWhenLatestEqualsSnapshotCurrent() {
        when(versionProvider.current()).thenReturn(new VersionResponse("v1.4.0-SNAPSHOT", null, "backend"));
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateCheckResponse result = service.check(false);

        assertThat(result.updateAvailable()).isFalse();
        assertThat(result.latestVersion()).isEqualTo("v1.4.0");
    }

    @Test
    void checkNeverSendsAuthorizationHeader() {
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        service.check(false);

        assertThat(lastAuthorization.get()).isNull();
    }

    @Test
    void checkUsesConfiguredWebBaseUrlAndStripsTrailingSlash() {
        SystemUpdateService service = newService(
            stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC), baseUrl + "///"
        );

        UpdateCheckResponse result = service.check(false);

        assertThat(lastPath.get()).isEqualTo("/OrtonY/smart-resume/releases/latest");
        assertThat(result.latestVersion()).isEqualTo("v1.4.0");
        assertThat(result.releaseUrl()).isEqualTo(baseUrl + RELEASE_TAG_PATH);
    }

    @Test
    void checkParsesSupportedRedirectStatuses() {
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
        int expectedRequests = 0;
        for (int status : new int[] {301, 302, 303, 307, 308}) {
            respondRedirect(status, "https://github.com" + RELEASE_TAG_PATH);
            expectedRequests += 1;

            UpdateCheckResponse result = service.check(true);

            assertThat(result.latestVersion()).isEqualTo("v1.4.0");
            assertThat(result.cached()).isFalse();
            assertThat(requestCount.get()).isEqualTo(expectedRequests);
        }
    }

    @Test
    void checkParsesRelativeRedirectLocation() {
        respondRedirect(302, "/OrtonY/smart-resume/releases/tag/v1.4.1");
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateCheckResponse result = service.check(false);

        assertThat(result.latestVersion()).isEqualTo("v1.4.1");
        assertThat(result.releaseUrl()).isEqualTo(baseUrl + "/OrtonY/smart-resume/releases/tag/v1.4.1");
    }

    @Test
    void checkParsesLocationWithQueryAndFragment() {
        respondRedirect(302, "https://github.com" + RELEASE_TAG_PATH + "?tab=readme#notes");
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateCheckResponse result = service.check(false);

        assertThat(result.latestVersion()).isEqualTo("v1.4.0");
        assertThat(result.releaseUrl()).isEqualTo(baseUrl + RELEASE_TAG_PATH);
    }

    @Test
    void checkReturnsFriendlyErrorOnNonRateLimitForbidden() {
        respondWith(403, "{\"message\":\"Forbidden\"}", Map.of());
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> service.check(false))
            .isInstanceOf(AppException.class)
            .satisfies(error -> {
                AppException appException = (AppException) error;
                assertThat(appException.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                assertThat(appException.getMessageKey()).isEqualTo("error.update.fetchFailed");
            });
    }

    @Test
    void checkReturnsFriendlyErrorOnMissingLocationHeader() {
        respondWith(302, "", Map.of());
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> service.check(false))
            .isInstanceOf(AppException.class)
            .satisfies(error -> {
                AppException appException = (AppException) error;
                assertThat(appException.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                assertThat(appException.getMessageKey()).isEqualTo("error.update.invalidResponse");
            });
    }

    @Test
    void checkReturnsFriendlyErrorOnNonReleaseLocation() {
        respondRedirect(302, "https://github.com/OrtonY/smart-resume/releases");
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> service.check(false))
            .isInstanceOf(AppException.class)
            .satisfies(error -> {
                AppException appException = (AppException) error;
                assertThat(appException.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                assertThat(appException.getMessageKey()).isEqualTo("error.update.invalidResponse");
            });
    }

    @Test
    void checkReturnsFriendlyErrorOnUnparsableTagInLocation() {
        respondRedirect(302, "https://github.com/OrtonY/smart-resume/releases/tag/not-a-version");
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> service.check(false))
            .isInstanceOf(AppException.class)
            .satisfies(error -> {
                AppException appException = (AppException) error;
                assertThat(appException.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                assertThat(appException.getMessageKey()).isEqualTo("error.update.invalidResponse");
            });
    }

    @Test
    void checkReturnsFriendlyErrorOnRateLimitWithoutCache() {
        respondWith(403, "{\"message\":\"API rate limit exceeded\"}", Map.of("x-ratelimit-remaining", "0"));
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> service.check(false))
            .isInstanceOf(AppException.class)
            .satisfies(error -> {
                AppException appException = (AppException) error;
                assertThat(appException.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                assertThat(appException.getMessageKey()).isEqualTo("error.update.rateLimited");
            });
        assertThatThrownBy(() -> service.check(false))
            .isInstanceOf(AppException.class)
            .satisfies(error -> assertThat(((AppException) error).getStatus())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
        assertThat(requestCount.get()).isEqualTo(1);
    }

    @Test
    void checkRespectsRetryAfterSeconds() {
        respondWith(429, "", Map.of("Retry-After", "120"));
        MutableClock clock = new MutableClock(FIXED_NOW);
        SystemUpdateService service = newService(stateDir.toString(), "", 10, clock);

        assertThatThrownBy(() -> service.check(false))
            .isInstanceOf(AppException.class)
            .satisfies(error -> assertThat(((AppException) error).getStatus())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS));

        clock.advance(Duration.ofSeconds(119));
        assertThatThrownBy(() -> service.check(true))
            .isInstanceOf(AppException.class)
            .satisfies(error -> assertThat(((AppException) error).getStatus())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
        assertThat(requestCount.get()).isEqualTo(1);

        clock.advance(Duration.ofSeconds(2));
        respondRedirect(302, "https://github.com" + RELEASE_TAG_PATH);
        UpdateCheckResponse recovered = service.check(false);

        assertThat(recovered.latestVersion()).isEqualTo("v1.4.0");
        assertThat(recovered.cached()).isFalse();
        assertThat(requestCount.get()).isEqualTo(2);
    }

    @Test
    void checkRespectsRetryAfterHttpDate() {
        Instant retryAt = FIXED_NOW.plus(Duration.ofMinutes(5));
        String httpDate = DateTimeFormatter.RFC_1123_DATE_TIME.format(retryAt.atZone(ZoneOffset.UTC));
        respondWith(429, "", Map.of("Retry-After", httpDate));
        MutableClock clock = new MutableClock(FIXED_NOW);
        SystemUpdateService service = newService(stateDir.toString(), "", 10, clock);

        assertThatThrownBy(() -> service.check(false)).isInstanceOf(AppException.class);

        clock.advance(Duration.ofMinutes(4).plusSeconds(59));
        assertThatThrownBy(() -> service.check(false)).isInstanceOf(AppException.class);
        assertThat(requestCount.get()).isEqualTo(1);

        clock.advance(Duration.ofSeconds(1));
        respondRedirect(302, "https://github.com" + RELEASE_TAG_PATH);
        UpdateCheckResponse recovered = service.check(false);

        assertThat(recovered.cached()).isFalse();
        assertThat(requestCount.get()).isEqualTo(2);
    }

    @Test
    void checkRespectsRateLimitResetHeader() {
        long resetEpoch = FIXED_NOW.plus(Duration.ofSeconds(300)).getEpochSecond();
        respondWith(429, "", Map.of("x-ratelimit-reset", String.valueOf(resetEpoch)));
        MutableClock clock = new MutableClock(FIXED_NOW);
        SystemUpdateService service = newService(stateDir.toString(), "", 10, clock);

        assertThatThrownBy(() -> service.check(false)).isInstanceOf(AppException.class);

        clock.advance(Duration.ofSeconds(299));
        assertThatThrownBy(() -> service.check(false)).isInstanceOf(AppException.class);
        assertThat(requestCount.get()).isEqualTo(1);

        clock.advance(Duration.ofSeconds(2));
        respondRedirect(302, "https://github.com" + RELEASE_TAG_PATH);
        UpdateCheckResponse recovered = service.check(false);

        assertThat(recovered.cached()).isFalse();
        assertThat(requestCount.get()).isEqualTo(2);
    }

    @Test
    void checkDefaultsToSixtySecondBackoffWithoutRateLimitHeaders() {
        respondWith(429, "", Map.of());
        MutableClock clock = new MutableClock(FIXED_NOW);
        SystemUpdateService service = newService(stateDir.toString(), "", 10, clock);

        assertThatThrownBy(() -> service.check(false)).isInstanceOf(AppException.class);

        clock.advance(Duration.ofSeconds(59));
        assertThatThrownBy(() -> service.check(false)).isInstanceOf(AppException.class);
        assertThat(requestCount.get()).isEqualTo(1);

        clock.advance(Duration.ofSeconds(2));
        respondRedirect(302, "https://github.com" + RELEASE_TAG_PATH);
        UpdateCheckResponse recovered = service.check(false);

        assertThat(recovered.cached()).isFalse();
        assertThat(requestCount.get()).isEqualTo(2);
    }

    @Test
    void checkReturnsCachedResultDuringRateLimitWindowEvenWhenExpiredAndForced() {
        MutableClock clock = new MutableClock(FIXED_NOW);
        SystemUpdateService service = newService(stateDir.toString(), "", 10, clock);

        UpdateCheckResponse first = service.check(false);
        assertThat(first.cached()).isFalse();
        assertThat(requestCount.get()).isEqualTo(1);

        clock.advance(Duration.ofMinutes(11));
        respondWith(429, "", Map.of("Retry-After", "120"));

        UpdateCheckResponse throttledWithCache = service.check(true);
        assertThat(throttledWithCache.cached()).isTrue();
        assertThat(throttledWithCache.latestVersion()).isEqualTo("v1.4.0");
        assertThat(throttledWithCache.checkedAt()).isEqualTo("2026-12-16T10:00:00Z");
        assertThat(requestCount.get()).isEqualTo(2);

        UpdateCheckResponse cachedNotForced = service.check(false);
        UpdateCheckResponse cachedForced = service.check(true);
        assertThat(cachedNotForced.cached()).isTrue();
        assertThat(cachedForced.cached()).isTrue();
        assertThat(requestCount.get()).isEqualTo(2);

        clock.advance(Duration.ofSeconds(121));
        respondRedirect(302, "https://github.com" + RELEASE_TAG_PATH);
        UpdateCheckResponse recovered = service.check(true);
        assertThat(recovered.cached()).isFalse();
        assertThat(requestCount.get()).isEqualTo(3);

        UpdateCheckResponse clearedForce = service.check(true);
        assertThat(clearedForce.cached()).isFalse();
        assertThat(requestCount.get()).isEqualTo(4);
    }

    @Test
    void checkReturnsCachedResultWhenFirstRateLimitedResponseHasCache() throws IOException {
        Files.createDirectories(stateDir);
        MutableClock clock = new MutableClock(FIXED_NOW);
        SystemUpdateService service = newService(stateDir.toString(), "", 10, clock);

        service.check(false);
        respondWith(
            403,
            "{\"message\":\"API rate limit exceeded\"}",
            Map.of("x-ratelimit-remaining", "0", "Retry-After", "90")
        );

        UpdateCheckResponse throttled = service.check(true);

        assertThat(throttled.cached()).isTrue();
        assertThat(throttled.latestVersion()).isEqualTo("v1.4.0");
        assertThat(requestCount.get()).isEqualTo(2);

        clock.advance(Duration.ofSeconds(30));
        UpdateCheckResponse duringWindow = service.check(false);
        assertThat(duringWindow.cached()).isTrue();
        assertThat(requestCount.get()).isEqualTo(2);
    }

    @Test
    void checkReturnsFriendlyErrorOnServerFailure() {
        respondWith(500, "{\"message\":\"boom\"}", Map.of());
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> service.check(false))
            .isInstanceOf(AppException.class)
            .satisfies(error -> {
                AppException appException = (AppException) error;
                assertThat(appException.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                assertThat(appException.getMessageKey()).isEqualTo("error.update.fetchFailed");
            });
    }

    @Test
    void checkReturnsFriendlyErrorOnNetworkFailure() {
        server.stop(0);
        server = null;
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> service.check(false))
            .isInstanceOf(AppException.class)
            .satisfies(error -> {
                AppException appException = (AppException) error;
                assertThat(appException.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                assertThat(appException.getMessageKey()).isEqualTo("error.update.fetchFailed");
            });
    }

    @Test
    void checkUsesCacheUntilForced() throws IOException {
        Files.createDirectories(stateDir);
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateCheckResponse first = service.check(false);
        UpdateCheckResponse second = service.check(false);
        UpdateCheckResponse forced = service.check(true);

        assertThat(first.cached()).isFalse();
        assertThat(second.cached()).isTrue();
        assertThat(second.checkedAt()).isEqualTo(first.checkedAt());
        assertThat(forced.cached()).isFalse();
        assertThat(requestCount.get()).isEqualTo(2);
    }

    @Test
    void checkCacheExpiresAfterTtl() throws IOException {
        Files.createDirectories(stateDir);
        MutableClock clock = new MutableClock(FIXED_NOW);
        SystemUpdateService service = newService(stateDir.toString(), "", 10, clock);

        service.check(false);
        clock.advance(Duration.ofMinutes(11));
        UpdateCheckResponse refreshed = service.check(false);

        assertThat(refreshed.cached()).isFalse();
        assertThat(requestCount.get()).isEqualTo(2);
    }

    @Test
    void requestRejectsInvalidVersionFormat() throws IOException {
        Files.createDirectories(stateDir);
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> service.requestUpdate(new UpdateRequest("1.4.0")))
            .isInstanceOf(AppException.class)
            .satisfies(error -> {
                AppException appException = (AppException) error;
                assertThat(appException.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                assertThat(appException.getMessageKey()).isEqualTo("error.update.invalidVersion");
            });
        assertThatThrownBy(() -> service.requestUpdate(new UpdateRequest("v1.4.0; touch pwned")))
            .isInstanceOf(AppException.class);
        assertThat(requestCount.get()).isZero();
        assertThat(Files.exists(stateDir.resolve("request.json"))).isFalse();
    }

    @Test
    void requestRejectsVersionThatIsNotLatestRelease() throws IOException {
        Files.createDirectories(stateDir);
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> service.requestUpdate(new UpdateRequest("v1.5.0")))
            .isInstanceOf(AppException.class)
            .satisfies(error -> {
                AppException appException = (AppException) error;
                assertThat(appException.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                assertThat(appException.getMessageKey()).isEqualTo("error.update.versionNotLatest");
                assertThat(appException.getMessageArgs()).containsExactly("v1.4.0");
            });
        assertThat(Files.exists(stateDir.resolve("request.json"))).isFalse();
    }

    @Test
    void requestInManualModeReturnsCommandWithoutWritingFile() throws IOException {
        Files.createDirectories(stateDir);
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateRequestResponse response = service.requestUpdate(new UpdateRequest("v1.4.0"));

        assertThat(response.mode()).isEqualTo("manual");
        assertThat(response.version()).isEqualTo("v1.4.0");
        assertThat(response.command()).isEqualTo("./update.sh v1.4.0");
        assertThat(response.requestId()).isNull();
        assertThat(Files.exists(stateDir.resolve("request.json"))).isFalse();
    }

    @Test
    void requestInUpdaterModeWritesRequestFile() throws IOException {
        Files.createDirectories(stateDir);
        Files.writeString(stateDir.resolve("updater.installed"), "");
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateRequestResponse response = service.requestUpdate(new UpdateRequest("v1.4.0"));

        assertThat(response.mode()).isEqualTo("updater");
        assertThat(response.version()).isEqualTo("v1.4.0");
        assertThat(response.command()).isNull();
        assertThat(response.requestId()).isNotBlank();

        Path requestFile = stateDir.resolve("request.json");
        assertThat(requestFile).exists();
        JsonNode payload = MAPPER.readTree(Files.readString(requestFile));
        assertThat(payload.path("requestId").asText()).isEqualTo(response.requestId());
        assertThat(payload.path("version").asText()).isEqualTo("v1.4.0");
        assertThat(payload.path("requestedBy").asText()).isEqualTo("admin");
        assertThat(payload.path("requestedAt").asText()).isEqualTo("2026-12-16T10:00:00Z");
    }

    @Test
    void requestFallsBackToManualWhenStateDirMissing() {
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateRequestResponse response = service.requestUpdate(new UpdateRequest("v1.4.0"));

        assertThat(response.mode()).isEqualTo("manual");
        assertThat(response.command()).isEqualTo("./update.sh v1.4.0");
        assertThat(service.check(false).mode()).isEqualTo("manual");
    }

    @Test
    void requestFallsBackToManualWhenStateDirIsNotUsable() throws IOException {
        Files.writeString(stateDir, "not a directory");
        SystemUpdateService service = newService(stateDir.toString(), "true", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateRequestResponse response = service.requestUpdate(new UpdateRequest("v1.4.0"));

        assertThat(response.mode()).isEqualTo("manual");
        assertThat(response.command()).isEqualTo("./update.sh v1.4.0");
    }

    @Test
    void updaterEnabledOverrideForcesUpdaterModeWithoutMarker() throws IOException {
        Files.createDirectories(stateDir);
        SystemUpdateService service = newService(stateDir.toString(), "true", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateCheckResponse result = service.check(false);

        assertThat(result.mode()).isEqualTo("updater");
    }

    @Test
    void updaterEnabledFalseOverridesMarkerFile() throws IOException {
        Files.createDirectories(stateDir);
        Files.writeString(stateDir.resolve("updater.installed"), "");
        SystemUpdateService service = newService(stateDir.toString(), "false", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateCheckResponse result = service.check(false);
        UpdateRequestResponse request = service.requestUpdate(new UpdateRequest("v1.4.0"));

        assertThat(result.mode()).isEqualTo("manual");
        assertThat(request.mode()).isEqualTo("manual");
        assertThat(Files.exists(stateDir.resolve("request.json"))).isFalse();
    }

    @Test
    void statusReturnsIdleWhenNoStateFilesExist() throws IOException {
        Files.createDirectories(stateDir);
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateStatusResponse status = service.getStatus();

        assertThat(status.mode()).isEqualTo("manual");
        assertThat(status.pending()).isFalse();
        assertThat(status.state()).isEqualTo("idle");
        assertThat(status.targetVersion()).isNull();
        assertThat(status.requestId()).isNull();
    }

    @Test
    void statusReadsStatusAndPendingRequestFiles() throws IOException {
        Files.createDirectories(stateDir);
        Files.writeString(stateDir.resolve("updater.installed"), "");
        Files.writeString(stateDir.resolve("status.json"), """
            {
              "state": "succeeded",
              "targetVersion": "v1.4.0",
              "previousVersion": "v1.3.4",
              "message": "updated",
              "startedAt": "2026-12-16T09:00:00Z",
              "finishedAt": "2026-12-16T09:01:00Z",
              "requestId": "req-1"
            }
            """);
        Files.writeString(stateDir.resolve("request.json"), "{\"requestId\":\"req-2\",\"version\":\"v1.4.0\"}");
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateStatusResponse status = service.getStatus();

        assertThat(status.mode()).isEqualTo("updater");
        assertThat(status.pending()).isTrue();
        assertThat(status.state()).isEqualTo("succeeded");
        assertThat(status.targetVersion()).isEqualTo("v1.4.0");
        assertThat(status.previousVersion()).isEqualTo("v1.3.4");
        assertThat(status.message()).isEqualTo("updated");
        assertThat(status.startedAt()).isEqualTo("2026-12-16T09:00:00Z");
        assertThat(status.finishedAt()).isEqualTo("2026-12-16T09:01:00Z");
        assertThat(status.requestId()).isEqualTo("req-1");
    }

    @Test
    void statusFallsBackToIdleOnCorruptStatusFile() throws IOException {
        Files.createDirectories(stateDir);
        Files.writeString(stateDir.resolve("status.json"), "{not-json");
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateStatusResponse status = service.getStatus();

        assertThat(status.state()).isEqualTo("idle");
        assertThat(status.pending()).isFalse();
    }

    @Test
    void adminIsRequiredForCheckRequestAndStatusButNotVersion() throws IOException {
        Files.createDirectories(stateDir);
        CurrentUserContext.set(new CurrentUserContext.AuthenticatedUser(2L, "member", false));
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> service.check(false))
            .isInstanceOf(AppException.class)
            .satisfies(error -> {
                AppException appException = (AppException) error;
                assertThat(appException.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(appException.getMessageKey()).isEqualTo("error.auth.adminRequired");
            });
        assertThatThrownBy(() -> service.requestUpdate(new UpdateRequest("v1.4.0")))
            .isInstanceOf(AppException.class)
            .satisfies(error -> assertThat(((AppException) error).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        assertThatThrownBy(service::getStatus)
            .isInstanceOf(AppException.class)
            .satisfies(error -> assertThat(((AppException) error).getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        assertThat(service.getVersion().version()).isEqualTo("v1.3.4");
        assertThat(requestCount.get()).isZero();
    }

    private SystemUpdateService newService(String stateDirValue, String updaterEnabled, long cacheMinutes, Clock clock) {
        return newService(stateDirValue, updaterEnabled, cacheMinutes, clock, baseUrl);
    }

    private SystemUpdateService newService(
        String stateDirValue,
        String updaterEnabled,
        long cacheMinutes,
        Clock clock,
        String webBaseUrl
    ) {
        UpdateProperties properties = new UpdateProperties(
            "OrtonY/smart-resume",
            webBaseUrl,
            stateDirValue,
            cacheMinutes,
            2,
            updaterEnabled
        );
        return new SystemUpdateService(properties, versionProvider, httpClient, MAPPER, clock);
    }

    private void respondRedirect(int status, String location) {
        respondWith(status, "", Map.of("Location", location));
    }

    private void respondWith(int status, String body, Map<String, String> headers) {
        responseStatus.set(status);
        responseBody.set(body);
        responseHeaders.set(headers);
    }

    private static final class MutableClock extends Clock {

        private Instant current;

        private MutableClock(Instant initial) {
            this.current = initial;
        }

        void advance(Duration duration) {
            current = current.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
