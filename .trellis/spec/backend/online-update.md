# Online Version Update (GitHub releases/latest redirect + GHCR + Host Updater)

> Active since the online update feature (`feature/online-update`); latest check now resolves the tag from `github.com/<repo>/releases/latest` redirect with rate-limit backoff. Backend APIs, compose/image tagging, host scripts, update card and updater conventions.

## Components

| Piece | Location |
|---|---|
| Build version info | `spring-boot-maven-plugin` `build-info` → `META-INF/build-info.properties` (version/buildTime/artifact) |
| Backend update module | `com.smartresume.system` (`SystemUpdateController`, `SystemUpdateService`, `UpdateVersionProvider`, `UpdateVersionComparator`, `UpdateProperties`) |
| Frontend card | `frontend/src/features/system/components/VersionUpdateCard.tsx` inside `WorkspaceSessionCard` (admin only) |
| Image release | `.github/workflows/release-images.yml` (tags `v*` → GHCR multi-arch images) |
| Host updater | `update.sh`, `updater/updater.sh`, `updater/install-systemd.sh` |
| State dir | `update-state/` (bind-mounted at `/app/update-state`; holds `request.json`, `status.json`, `updater.installed`; contents gitignored, `.gitkeep` tracked) |

## Backend APIs & config

- `GET /api/system/update/version` (authenticated): `{version, buildTime, artifact}`; falls back to `pom.properties`/`dev` when build-info is absent.
- `GET /api/system/update/check?force=false` (**admin**): server-side `GET ${web-base-url}/${github-repo}/releases/latest` with redirects disabled (`HttpClient.Redirect.NEVER`) and headers `Accept: text/html,application/xhtml+xml`, `User-Agent: smart-resume-updater`; no `Authorization` header. Accepts 301/302/303/307/308, parses the `Location` path segment after `/releases/tag/` (absolute or relative, ignores query/fragment), validates the tag with `UpdateVersionComparator.isParsable`, and sets `releaseUrl = ${web-base-url}/${repo}/releases/tag/${tag}`. `releaseName` / `releaseNotes` / `publishedAt` are `null` (redirect has no metadata; UI shows no-notes fallback + Release link). Semver compare (`v` stripped, `-SNAPSHOT` ignored); 10 min in-memory cache, `force=true` bypasses cache except inside a rate-limit window.
- Rate-limit contract: HTTP 429, or 403 judged rate-limited (`x-ratelimit-remaining: 0`, present `Retry-After`/`x-ratelimit-reset`, or rate-limit wording in body) records volatile in-memory `rateLimitedUntil`:
  - Resolution order: `Retry-After` (non-negative seconds or RFC 1123 HTTP-date) → `x-ratelimit-reset` (Unix seconds) → `now + 60s`.
  - While `now < rateLimitedUntil`: send **no** GitHub request (even with `force=true`); return cached check result (including expired cache) with `cached=true` if present, else throw 429 `error.update.rateLimited`.
  - First throttled response records the window and returns cache if present, else throws 429.
  - A successful fetch clears `rateLimitedUntil`.
  - No automatic retry loops.
- Error matrix: missing/unparsable `Location`, unsupported tag, or 200 without valid Location → 502 `error.update.invalidResponse`; 404 → 404 `error.update.releaseNotFound`; non-rate-limit 403 / 5xx / network failure → 502 `error.update.fetchFailed`; active rate-limit window without cache → 429 `error.update.rateLimited`.
- `POST /api/system/update/request` (**admin**) `{version}`: must match `^v\d+\.\d+\.\d+$` **and** equal the latest release tag. `updater` mode writes `update-state/request.json` atomically and returns `requestId`; `manual` mode returns `./update.sh vX.Y.Z` without writing (state dir missing/unwritable degrades to manual).
- `GET /api/system/update/status` (**admin**): reads `status.json` + pending request + computed mode (`updater` if `${state-dir}/updater.installed` exists, or `SMART_RESUME_UPDATE_UPDATER_ENABLED=true|false` overrides); idle when no files.
- Admin checks use `CurrentUserContext.requireAdmin()`; non-admin gets 403.
- Config env vars: `SMART_RESUME_UPDATE_GITHUB_REPO` (default `OrtonY/smart-resume`), `SMART_RESUME_UPDATE_WEB_BASE_URL` (default `https://github.com`), `SMART_RESUME_UPDATE_STATE_DIR` (default `./update-state`, compose `/app/update-state`), `SMART_RESUME_UPDATE_CACHE_MINUTES` (10), `SMART_RESUME_UPDATE_TIMEOUT_SECONDS` (5), `SMART_RESUME_UPDATE_UPDATER_ENABLED`. Legacy `SMART_RESUME_UPDATE_GITHUB_TOKEN` / `SMART_RESUME_UPDATE_API_BASE_URL` are no longer read.
- Required tests (`SystemUpdateServiceTest`): 301/302/303/307/308 parsing, relative Location and query/fragment Location, missing/invalid/unsupported Location, no `Authorization` header, `Retry-After` seconds and HTTP-date, `x-ratelimit-reset`, default 60s fallback, cache returned during window with `cached=true`, zero upstream requests inside window (incl. `force=true`), recovery after window clears the limit, plus existing cache/request/status/admin behavior.

## Images & release

- Compose: `image: ${IMAGE_REGISTRY:-ghcr.io}/ortony/smart-resume-{backend,frontend}:${APP_VERSION:-v1.3.4}` with `build:` kept for local/first builds; backend bind-mounts `./update-state:/app/update-state` and passes `SMART_RESUME_UPDATE_WEB_BASE_URL: ${UPDATE_GITHUB_WEB_BASE_URL:-https://github.com}`.
- `.env.example`: `APP_VERSION`, `IMAGE_REGISTRY=ghcr.io`, `UPDATE_GITHUB_REPO`, `UPDATE_GITHUB_WEB_BASE_URL` (no token; legacy `UPDATE_GITHUB_TOKEN` is ignored). Never add an explicit compose project `name:` — existing deployments rely on the directory-name project and `smart-resume_postgres_data` volume.
- Workflow: on `v*` tag; backend matrix builds targets `x86`→linux/amd64 and `arm64`→linux/arm64, pushes `...:<tag>-<arch>`, then `imagetools create` combines into `...:<tag>`; frontend builds `linux/amd64,linux/arm64`; uppercase owner is lowercased for GHCR. GHCR packages must be public or the server needs `docker login ghcr.io`.

## Frontend update card

- `VersionUpdateCard` (admin System Settings): current version/build time, then a single horizontal row with the `检查更新` button on the left (`flexShrink: 0`) and the result/error area on its right (`flex: 1 1 0; minWidth: 0`); results never wrap below the button.
- Single-line inline alerts (check error, up-to-date notice) use `INLINE_ALERT_STYLE = { padding: '4px 12px' }` so their 32px border height matches the default Ant Design button height. The multi-line available-update alert keeps natural height with release notes/link/`更新` button.
- Manual command block, updater progress alert, status polling and confirmation modal behavior are unchanged.

## Host update safety rules (`update.sh`)

1. Run in the existing deployment directory (same compose project); never `docker compose down -v`, never `docker volume rm`, never change project name/directory.
2. Lock via `update-state/update.lock`; refuse concurrent runs.
3. Back up before switching to `backup/pre-<tag>-<ts>/`: `.env`, `docker-compose.yml`, `docker/nginx/` (incl. ssl), `pg_dump` (gzip, via `docker compose exec -T database sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB"'`). Stop if backup fails.
4. Modify **only** the `APP_VERSION=` line in `.env` (append if missing); all other lines untouched.
5. `docker compose pull backend frontend` (skipped with `--no-pull`) then `docker compose up -d --no-build`; never recreate/remove `database`.
6. Verify: backend `/actuator/health` UP, nginx `/health` (through the proxy path too), database healthy; assert `smart-resume-db` container ID and the postgres volume name + `CreatedAt` unchanged; write `update-state/status.json` (`succeeded`).
7. On failure: restore `.env` backup → switch old tag → `up -d --no-build` (pull old tag if missing) → verify → `status.json` = `rolled_back`. Never auto drop/restore the DB; `--restore-db <dump.sql.gz> --yes` is an explicit guarded command (backs up current DB first, stops backend, restores `pg_dump --clean --if-exists` dump, restarts, verifies health).
8. Keep the latest 5 `backup/pre-*` directories; `--yes` is required for non-interactive runs (updater passes it).
9. `find_latest_tag` (when no tag argument): GET `${web_base}/${repo}/releases/latest` without following redirects (curl: no `-L`, `-D - -o /dev/null`; wget: `-S -O /dev/null --max-redirect=0`) and extract the tag after `/releases/tag/` from the `Location` header; missing or unrecognized Location fails with an error. `UPDATE_GITHUB_REPO` / `UPDATE_GITHUB_WEB_BASE_URL` env vars override `.env`.

## Updater

- `updater/updater.sh [--once] [--no-pull]`: if `update-state/request.json` exists and no lock, validate version, run `update.sh <version>`, clean `request.json`, append `backup/updater.log`; clears stale requests.
- `updater/install-systemd.sh`: renders `smart-resume-updater.service` (`--once`, WorkingDirectory = deployment dir) + `.timer` (30s), writes `update-state/updater.installed`, `chmod 777 update-state` (backend container user is non-root), enables timer. Without systemd use cron: `* * * * * cd /path && ./updater/updater.sh --once >> backup/updater.log 2>&1`.

## Wrong vs Correct

```bash
# Wrong: follow the redirect to the HTML release page
curl -fsSL --max-time 10 "https://github.com/OrtonY/smart-resume/releases/latest"

# Correct: keep redirects unfollowed and parse the Location header
curl -sS --max-time 10 -D - -o /dev/null "https://github.com/OrtonY/smart-resume/releases/latest" \
  | tr -d '\r' | sed -n 's/^[Ll]ocation: //p'
```

```java
// Wrong: force=true skips cache and keeps hitting GitHub while rate-limited
if (!force && cached != null && now.isBefore(cached.expiresAt())) { ... }

// Correct: check the rate-limit window BEFORE force/cache logic
if (limitedUntil != null && now.isBefore(limitedUntil)) {
    return cachedDuringRateLimit(); // cached result (even expired) or 429 error.update.rateLimited
}
```

## Known caveats

- nginx caches upstream IPs; after backend/frontend recreation `update.sh` recreates nginx too (and health-checks through it). `nginx:1.31` lacks `wget`, so compose/frontend healthchecks use `curl`.
- Updates via images only swap backend/frontend images; if a release changes `docker-compose.yml`/nginx templates, apply those manually.
- Version tag must be semver `vX.Y.Z`. Redirect parsing avoids the 60/h unauthenticated REST API quota; rate-limit headers (`Retry-After` / `x-ratelimit-reset`) are still honored if GitHub throttles the web endpoint. Release notes/published time are not available from the redirect.
- Verify changes to the flow with the isolated Docker drill (temp dir + non-conflicting ports + own project/volumes; clean up test images and never touch existing `smart-resume_*` containers/volumes/images).
