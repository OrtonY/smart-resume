# Online Version Update (GitHub Release + GHCR + Host Updater)

> Active since the online update feature (`feature/online-update`). Backend APIs, compose/image tagging, host scripts and updater conventions.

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
- `GET /api/system/update/check?force=false` (**admin**): server-side `GET ${api-base-url}/repos/${github-repo}/releases/latest` (5s timeout, optional bearer token); semver compare (`v` stripped, `-SNAPSHOT` ignored); 10 min in-memory cache, `force=true` bypasses; failures throw friendly `AppException`.
- `POST /api/system/update/request` (**admin**) `{version}`: must match `^v\d+\.\d+\.\d+$` **and** equal the latest release tag. `updater` mode writes `update-state/request.json` atomically and returns `requestId`; `manual` mode returns `./update.sh vX.Y.Z` without writing (state dir missing/unwritable degrades to manual).
- `GET /api/system/update/status` (**admin**): reads `status.json` + pending request + computed mode (`updater` if `${state-dir}/updater.installed` exists, or `SMART_RESUME_UPDATE_UPDATER_ENABLED=true|false` overrides); idle when no files.
- Admin checks use `CurrentUserContext.requireAdmin()`; non-admin gets 403.
- Config env vars: `SMART_RESUME_UPDATE_GITHUB_REPO` (default `OrtonY/smart-resume`), `SMART_RESUME_UPDATE_GITHUB_TOKEN`, `SMART_RESUME_UPDATE_API_BASE_URL` (default `https://api.github.com`), `SMART_RESUME_UPDATE_STATE_DIR` (default `./update-state`, compose `/app/update-state`), `SMART_RESUME_UPDATE_CACHE_MINUTES` (10), `SMART_RESUME_UPDATE_TIMEOUT_SECONDS` (5), `SMART_RESUME_UPDATE_UPDATER_ENABLED`.

## Images & release

- Compose: `image: ${IMAGE_REGISTRY:-ghcr.io}/ortony/smart-resume-{backend,frontend}:${APP_VERSION:-v1.3.4}` with `build:` kept for local/first builds; backend bind-mounts `./update-state:/app/update-state`.
- `.env.example`: `APP_VERSION`, `IMAGE_REGISTRY=ghcr.io`, `UPDATE_GITHUB_REPO`, `UPDATE_GITHUB_TOKEN` (empty). Never add an explicit compose project `name:` — existing deployments rely on the directory-name project and `smart-resume_postgres_data` volume.
- Workflow: on `v*` tag; backend matrix builds targets `x86`→linux/amd64 and `arm64`→linux/arm64, pushes `...:<tag>-<arch>`, then `imagetools create` combines into `...:<tag>`; frontend builds `linux/amd64,linux/arm64`; uppercase owner is lowercased for GHCR. GHCR packages must be public or the server needs `docker login ghcr.io`.

## Host update safety rules (`update.sh`)

1. Run in the existing deployment directory (same compose project); never `docker compose down -v`, never `docker volume rm`, never change project name/directory.
2. Lock via `update-state/update.lock`; refuse concurrent runs.
3. Back up before switching to `backup/pre-<tag>-<ts>/`: `.env`, `docker-compose.yml`, `docker/nginx/` (incl. ssl), `pg_dump` (gzip, via `docker compose exec -T database sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB"'`). Stop if backup fails.
4. Modify **only** the `APP_VERSION=` line in `.env` (append if missing); all other lines untouched.
5. `docker compose pull backend frontend` (skipped with `--no-pull`) then `docker compose up -d --no-build`; never recreate/remove `database`.
6. Verify: backend `/actuator/health` UP, nginx `/health` (through the proxy path too), database healthy; assert `smart-resume-db` container ID and the postgres volume name + `CreatedAt` unchanged; write `update-state/status.json` (`succeeded`).
7. On failure: restore `.env` backup → switch old tag → `up -d --no-build` (pull old tag if missing) → verify → `status.json` = `rolled_back`. Never auto drop/restore the DB; `--restore-db <dump.sql.gz> --yes` is an explicit guarded command (backs up current DB first, stops backend, restores `pg_dump --clean --if-exists` dump, restarts, verifies health).
8. Keep the latest 5 `backup/pre-*` directories; `--yes` is required for non-interactive runs (updater passes it).

## Updater

- `updater/updater.sh [--once] [--no-pull]`: if `update-state/request.json` exists and no lock, validate version, run `update.sh <version>`, clean `request.json`, append `backup/updater.log`; clears stale requests.
- `updater/install-systemd.sh`: renders `smart-resume-updater.service` (`--once`, WorkingDirectory = deployment dir) + `.timer` (30s), writes `update-state/updater.installed`, `chmod 777 update-state` (backend container user is non-root), enables timer. Without systemd use cron: `* * * * * cd /path && ./updater/updater.sh --once >> backup/updater.log 2>&1`.

## Known caveats

- nginx caches upstream IPs; after backend/frontend recreation `update.sh` recreates nginx too (and health-checks through it). `nginx:1.31` lacks `wget`, so compose/frontend healthchecks use `curl`.
- Updates via images only swap backend/frontend images; if a release changes `docker-compose.yml`/nginx templates, apply those manually.
- Version tag must be semver `vX.Y.Z`; GitHub API is rate-limited without a token (cache + `force` on demand).
- Verify changes to the flow with the isolated Docker drill (temp dir + non-conflicting ports + own project/volumes; clean up test images and never touch existing `smart-resume_*` containers/volumes/images).
