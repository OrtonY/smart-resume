package com.smartresume.system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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

    @TempDir
    Path tempDir;

    private HttpServer server;
    private final AtomicInteger requestCount = new AtomicInteger();
    private final AtomicInteger responseStatus = new AtomicInteger(200);
    private final AtomicReference<String> responseBody = new AtomicReference<>("");
    private final AtomicReference<Map<String, String>> responseHeaders = new AtomicReference<>(Map.of());
    private final AtomicReference<String> lastAuthorization = new AtomicReference<>();
    private final AtomicReference<String> lastAccept = new AtomicReference<>();

    private UpdateVersionProvider versionProvider;
    private Path stateDir;
    private HttpClient httpClient;
    private String baseUrl;

    @BeforeEach
    void setUp() throws IOException {
        stateDir = tempDir.resolve("update-state");
        versionProvider = mock(UpdateVersionProvider.class);
        when(versionProvider.current()).thenReturn(new VersionResponse("v1.3.4", "2026-12-01T00:00:00Z", "backend"));
        httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        CurrentUserContext.set(new CurrentUserContext.AuthenticatedUser(1L, "admin", true));

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/repos/OrtonY/smart-resume/releases/latest", exchange -> {
            requestCount.incrementAndGet();
            lastAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastAccept.set(exchange.getRequestHeaders().getFirst("Accept"));
            responseHeaders.get().forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            byte[] bytes = responseBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(responseStatus.get(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        respondWith(200, releaseJson("v1.4.0", "Release v1.4.0", "## Changes\n- item", "https://github.com/OrtonY/smart-resume/releases/tag/v1.4.0", "2026-12-15T08:30:00Z"), Map.of());
    }

    @AfterEach
    void tearDown() {
        CurrentUserContext.clear();
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void checkReturnsUpdateDetailsWhenLatestIsNewer() throws IOException {
        Files.createDirectories(stateDir);
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateCheckResponse result = service.check(false);

        assertThat(result.currentVersion()).isEqualTo("v1.3.4");
        assertThat(result.latestVersion()).isEqualTo("v1.4.0");
        assertThat(result.updateAvailable()).isTrue();
        assertThat(result.releaseName()).isEqualTo("Release v1.4.0");
        assertThat(result.releaseNotes()).isEqualTo("## Changes\n- item");
        assertThat(result.releaseUrl()).isEqualTo("https://github.com/OrtonY/smart-resume/releases/tag/v1.4.0");
        assertThat(result.publishedAt()).isEqualTo("2026-12-15T08:30:00Z");
        assertThat(result.checkedAt()).isEqualTo("2026-12-16T10:00:00Z");
        assertThat(result.cached()).isFalse();
        assertThat(result.mode()).isEqualTo("manual");
        assertThat(requestCount.get()).isEqualTo(1);
        assertThat(lastAccept.get()).isEqualTo("application/vnd.github+json");
        assertThat(lastAuthorization.get()).isNull();
    }

    @Test
    void checkReportsUpToDateWhenLatestEqualsSnapshotCurrent() throws IOException {
        Files.createDirectories(stateDir);
        when(versionProvider.current()).thenReturn(new VersionResponse("v1.4.0-SNAPSHOT", null, "backend"));
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        UpdateCheckResponse result = service.check(false);

        assertThat(result.updateAvailable()).isFalse();
        assertThat(result.latestVersion()).isEqualTo("v1.4.0");
    }

    @Test
    void checkSendsTokenWhenConfigured() throws IOException {
        Files.createDirectories(stateDir);
        SystemUpdateService service = newService(stateDir.toString(), "", "secret-token", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        service.check(false);

        assertThat(lastAuthorization.get()).isEqualTo("Bearer secret-token");
    }

    @Test
    void checkReturnsFriendlyErrorOnRateLimit() {
        respondWith(403, "{\"message\":\"API rate limit exceeded\"}", Map.of("x-ratelimit-remaining", "0"));
        SystemUpdateService service = newService(stateDir.toString(), "", 10, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

        assertThatThrownBy(() -> service.check(false))
            .isInstanceOf(AppException.class)
            .satisfies(error -> {
                AppException appException = (AppException) error;
                assertThat(appException.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                assertThat(appException.getMessageKey()).isEqualTo("error.update.rateLimited");
            });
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
    void checkReturnsFriendlyErrorOnInvalidPayload() {
        respondWith(200, "{\"tag_name\":\"not-a-version\"}", Map.of());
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
        return newService(stateDirValue, updaterEnabled, "", cacheMinutes, clock);
    }

    private SystemUpdateService newService(String stateDirValue, String updaterEnabled, String token, long cacheMinutes, Clock clock) {
        UpdateProperties properties = new UpdateProperties(
            "OrtonY/smart-resume",
            token,
            baseUrl,
            stateDirValue,
            cacheMinutes,
            2,
            updaterEnabled
        );
        return new SystemUpdateService(properties, versionProvider, httpClient, MAPPER, clock);
    }

    private void respondWith(int status, String body, Map<String, String> headers) {
        responseStatus.set(status);
        responseBody.set(body);
        responseHeaders.set(headers);
    }

    private String releaseJson(String tag, String name, String notes, String url, String publishedAt) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("tag_name", tag);
        node.put("name", name);
        node.put("body", notes);
        node.put("html_url", url);
        node.put("published_at", publishedAt);
        return node.toString();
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
