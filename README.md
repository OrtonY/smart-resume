# Smart Resume

[中文说明](./README.zh-CN.md)

Smart Resume is a private, multi-user resume workspace for creating, improving, sharing, exporting, and rehearsing resumes with AI. It combines a Spring Boot backend with a React + Vite frontend and covers the full resume workflow: account access, structured editing, live preview, templates, scoring, public sharing, PDF export, submissions, and interview practice.

## Highlights

- Multi-user login and registration with admin-controlled registration settings
- Resume hub for creating, editing, copying, deleting, recovering, versioning, and sharing resumes
- Structured editor with real-time preview, A4 preview, section settings, and template management
- AI provider configuration, resume chat, resume scoring, translation, and interview assistance
- Interview workspace with target company context, AI answer suggestions, chat history, and reports
- Submission tracking for job applications and resume delivery
- BOSS Zhipin browser extension for capturing job details, saving applications, and generating AI cover letters
- Two PDF export paths:
  - Quick export in the browser with `html2canvas` and `jspdf`
  - High-quality server-side export with Playwright and Chromium

## Product Screenshots

### Web Experience

#### Access and Workspace

| Login | Resume Homepage |
|---|---|
| <img src="./docs/web/login.png" alt="Web login" width="420"> | <img src="./docs/web/resume-homepage.png" alt="Web resume homepage" width="420"> |

| AI Configuration | Recycle Bin |
|---|---|
| <img src="./docs/web/AI-config.png" alt="Web AI configuration" width="420"> | <img src="./docs/web/Recycle.png" alt="Web recycle bin" width="420"> |

#### Resume Editing and Preview

| Resume Editor | A4 Preview |
|---|---|
| <img src="./docs/web/resume-edit.png" alt="Web resume editor" width="420"> | <img src="./docs/web/resume-a4-preview.png" alt="Web A4 resume preview" width="420"> |

| Resume Chat | Resume Translation |
|---|---|
| <img src="./docs/web/resume-chat.png" alt="Web resume chat" width="420"> | <img src="./docs/web/resume-translate.png" alt="Web resume translation" width="420"> |

| Score Overview | Score Details | Score Suggestions |
|---|---|---|
| <img src="./docs/web/resume-score1.png" alt="Web resume score overview" width="300"> | <img src="./docs/web/resume-score2.png" alt="Web resume score details" width="300"> | <img src="./docs/web/resume-score3.png" alt="Web resume score suggestions" width="300"> |

| Resume Version | Resume Share | Share Detail |
|---|---|---|
| <img src="./docs/web/resume-version.png" alt="Web resume version" width="300"> | <img src="./docs/web/resume-share.png" alt="Web resume share" width="300"> | <img src="./docs/web/resume-share-detail.png" alt="Web resume share detail" width="300"> |

#### Templates and Submissions

| Template Homepage | Template Editor | Resume Import |
|---|---|---|
| <img src="./docs/web/template-homepage.png" alt="Web template homepage" width="300"> | <img src="./docs/web/template-edit.png" alt="Web template editor" width="300"> | <img src="./docs/web/template-resume-import.png" alt="Web resume import from template" width="300"> |

| Submission Tracking |
|---|
| <img src="./docs/web/submission.png" alt="Web submission tracking" width="420"> |

#### Interview Practice

| Interview Homepage | Interview Chat |
|---|---|
| <img src="./docs/web/interview-homepage.png" alt="Web interview homepage" width="420"> | <img src="./docs/web/interview-chat.png" alt="Web interview chat" width="420"> |

| AI Answer | Interview Report 1 | Interview Report 2 |
|---|---|---|
| <img src="./docs/web/interview-ai-answer.png" alt="Web interview AI answer" width="300"> | <img src="./docs/web/interview-report1.png" alt="Web interview report overview" width="300"> | <img src="./docs/web/interview-report2.png" alt="Web interview report details" width="300"> |

### Mobile Experience

#### Access and Workspace

| Login | Resume Homepage | AI Configuration |
|---|---|---|
| <img src="./docs/mobile/login.png" alt="Mobile login" width="220"> | <img src="./docs/mobile/resume-homepage.png" alt="Mobile resume homepage" width="220"> | <img src="./docs/mobile/AI-config.png" alt="Mobile AI configuration" width="220"> |

| Recycle Bin | Submission Tracking | Resume Settings |
|---|---|---|
| <img src="./docs/mobile/Recycle.png" alt="Mobile recycle bin" width="220"> | <img src="./docs/mobile/submission.png" alt="Mobile submission tracking" width="220"> | <img src="./docs/mobile/resume-settings.png" alt="Mobile resume settings" width="220"> |

#### Resume Editing and Sharing

| Resume Editor | Resume Preview | Resume Chat |
|---|---|---|
| <img src="./docs/mobile/resume-edit.png" alt="Mobile resume editor" width="220"> | <img src="./docs/mobile/resume-preview.png" alt="Mobile resume preview" width="220"> | <img src="./docs/mobile/resume-chat.png" alt="Mobile resume chat" width="220"> |

| Score Overview | Score Details | Share Detail |
|---|---|---|
| <img src="./docs/mobile/resume-score1.png" alt="Mobile resume score overview" width="220"> | <img src="./docs/mobile/resume-score2.png" alt="Mobile resume score details" width="220"> | <img src="./docs/mobile/resume-share-detail.png" alt="Mobile resume share detail" width="220"> |

| Version List | Version Detail |
|---|---|
| <img src="./docs/mobile/resume-version1.png" alt="Mobile resume version list" width="220"> | <img src="./docs/mobile/resume-version2.png" alt="Mobile resume version detail" width="220"> |

#### Templates and Interviews

| Template Homepage | Template Editor |
|---|---|
| <img src="./docs/mobile/template-homepage.png" alt="Mobile template homepage" width="220"> | <img src="./docs/mobile/template-edit.png" alt="Mobile template editor" width="220"> |

| Interview Homepage | Target Company | Interview Chat |
|---|---|---|
| <img src="./docs/mobile/interview-homepage.png" alt="Mobile interview homepage" width="220"> | <img src="./docs/mobile/interview-target-company.png" alt="Mobile interview target company" width="220"> | <img src="./docs/mobile/interview-chat.png" alt="Mobile interview chat" width="220"> |

| AI Answer | Interview Report |
|---|---|
| <img src="./docs/mobile/interview-ai-answer.png" alt="Mobile interview AI answer" width="220"> | <img src="./docs/mobile/interview-report.png" alt="Mobile interview report" width="220"> |

### Browser Extension

| Login | Service URL |
|---|---|
| <img src="./docs/extension/login.png" alt="Browser extension login" width="220"> | <img src="./docs/extension/url-config.png" alt="Browser extension service URL configuration" width="220"> |

| Job Capture | AI Cover Letter |
|---|---|
| <img src="./docs/extension/control-page.png" alt="Browser extension BOSS job capture" width="420"> | <img src="./docs/extension/ai-cover-letter.png" alt="Browser extension AI cover letter" width="420"> |

## Tech Stack

### Backend

- Java 21
- Spring Boot 3.5.14
- PostgreSQL
- Flyway
- MyBatis-Flex
- Spring AI
- Playwright 1.60.0 for high-quality PDF export

### Frontend

- React 19.2
- TypeScript
- Vite 8
- Ant Design 6
- React Router 7
- `html2canvas` and `jspdf` for quick browser-side PDF export

### Browser Extension

- TypeScript
- Vite
- Chrome extension APIs

## Repository Layout

```text
smart-resume/
|-- backend/   Spring Boot API, database migrations, domain services, PDF export
|-- browser-extension/  BOSS Zhipin browser extension for job capture and cover letters
|-- docs/      README screenshots and supporting assets
|-- frontend/  React application for workspace, editor, sharing, templates, and interviews
`-- .trellis/  Project workflow, specs, and task records
```

## Getting Started

### Prerequisites

- Java 21
- Node.js 20.19+ and npm
- PostgreSQL

Optional for AI features:

- An OpenAI-compatible API key
- A DeepSeek API key
- Or a local Ollama instance

### 1. Clone the Repository

```bash
git clone <your-repo-url>
cd smart-resume
```

### 2. Prepare PostgreSQL

Create a database named `smart_resume`:

```sql
CREATE DATABASE smart_resume;
```

Default backend settings:

- Database URL: `jdbc:postgresql://localhost:5432/smart_resume`
- Username: `postgres`
- Password: `postgres`
- Backend port: `8080`

You can override them with environment variables:

```bash
export SMART_RESUME_DB_URL=jdbc:postgresql://localhost:5432/smart_resume
export SMART_RESUME_DB_USERNAME=postgres
export SMART_RESUME_DB_PASSWORD=postgres
export SMART_RESUME_BACKEND_PORT=8080
export SMART_RESUME_TOKEN_SECRET=change-this-secret
```

In PowerShell, use `$env:NAME='value'` instead of `export`.

### 3. Install Frontend Dependencies

```bash
cd frontend
npm install
cd ..
```

## Run the Application

### Option A: Docker (Recommended for Production)

Deploy the entire stack (PostgreSQL 17.6, Spring Boot 3, React, Nginx) with one command:

```bash
# Copy environment configuration
cp .env.example .env

# Edit configuration (modify passwords and secrets for production)
vim .env

# Deploy with Docker Compose
docker-compose up -d
```

Or run the deployment helper, which creates `.env` when needed, checks ports and HTTPS certificates, then starts the stack:

```bash
./deploy.sh
```

Access the application at `http://localhost` by default, or at the `APP_DOMAIN`/HTTPS URL configured in `.env`.

**ARM64 hosts (Apple Silicon / ARM servers):** set `DOCKER_IMAGE_ARCH=arm64` in `.env` so the backend image is built with ARM64-compatible base images. The default value `x86` keeps the original x86_64 images, so x86_64 hosts need no change.

### RAG knowledge base: built-in / external MinerU and external PostgreSQL

- Default `docker compose up -d` also starts the built-in `mineru` service (MinerU 3.4.5 CPU pipeline, internal-only `http://mineru:8000`, no host port). The first image build and first PDF parse are slow; failures fall back to PDFBox and are marked degraded. GPU mode only requires changing `MINERU_DEVICE_MODE` in `.env` to `cuda` (requires an NVIDIA GPU and Docker GPU runtime); Compose automatically starts the built-in `mineru-gpu` service and skips the CPU one.
- External MinerU: just set `SMART_RESUME_MINERU_BASE_URL=http://<host>:8000` in the root `.env`; `docker compose up -d` automatically skips the built-in `mineru` service (no extra override file needed).
- External PostgreSQL (requires `vector` + `pg_trgm`): just set `SMART_RESUME_DB_URL` (plus `SMART_RESUME_DB_USERNAME`, `SMART_RESUME_DB_PASSWORD`) in `.env`; `docker compose` automatically disables the built-in `database` service and the backend uses that connection string. A startup preflight reports missing extensions or permissions clearly. In external DB mode `update.sh` skips DB container/volume checks and uses the connection string for `pg_dump` / `--restore-db`.
- Leaving those variables unset keeps the built-in database and MinerU sidecar; external DB and external MinerU can be configured independently.
- The `COMPOSE_PROFILES=...` line in `.env.example` derives the active built-in service profiles (db-internal / cpu / cuda) from those three variables; keep it in `.env`. When upgrading an older `.env`, add the `MINERU_DEVICE_MODE` and `COMPOSE_PROFILES` lines from `.env.example`.

See the [Docker Deployment Guide](docker/README.md) for commands and environment variables.

### Online Updates

Prebuilt multi-architecture images are published to GitHub Container Registry (GHCR) by `.github/workflows/release-images.yml` when a `v*` tag is pushed (`ghcr.io/ortony/smart-resume-backend:<tag>` and `ghcr.io/ortony/smart-resume-frontend:<tag>`). The same workflow automatically creates the GitHub Release with generated release notes once the images and manifest are published. The Compose file references `${IMAGE_REGISTRY:-ghcr.io}` and `${APP_VERSION:-v1.3.8}` while keeping `build:` for local and first-time builds.

**Prerequisites**

- Make the GHCR packages public (recommended), or log in on the server with a PAT that has `read:packages`: `docker login ghcr.io -u <github-user>`.
- Keep the deployment directory and Compose project name unchanged. The default project name is the directory name; moving or renaming the directory creates new volumes and loses data.

**Check and update from the UI**

- Administrators see a "Version Update" card in System Settings with the current version and a "Check for Updates" button. Check results appear as a small icon beside the button and update progress as a small icon beside the current version; hover or keyboard-focus the icon to open a popover with details (the popover includes an "Update" button when a new version is available). Nothing pushes the password form below down.
- Update checks request `https://github.com/<repo>/releases/latest` and parse the redirect `Location` for the latest tag (override with `SMART_RESUME_UPDATE_WEB_BASE_URL`, default `https://github.com`; no token needed). When GitHub rate-limits the check (`Retry-After` / `x-ratelimit-reset`), the backend waits for the reset window, skips further requests and returns cached data or a friendly retry message.
- Docker Compose deployments start an `updater` sidecar (`smart-resume-updater`) by default. It writes the `update-state/updater.installed` marker automatically; after you click "Update" and confirm, the UI writes `update-state/request.json` and the sidecar launches an isolated job container that runs `update.sh` to back up, pull images, switch versions, verify health and roll back on failure. No manual script execution is required; the UI polls `update-state/status.json` and shows progress in the status icon popover.
- `manual` mode is only a fallback when the updater is disabled/unavailable (for example `SMART_RESUME_UPDATE_UPDATER_ENABLED=false` or running the backend from source). In that mode the status icon popover shows the copyable `./update.sh vX.Y.Z` command.
- Existing Docker deployments upgrading to this version must sync the latest `docker-compose.yml` and `updater/` (including `Dockerfile` and `sidecar-updater.sh`), then run `docker compose up -d`. The updater image uses its own fixed `latest` tag (the release workflow publishes multi-arch images), so it is not recreated mid-update.

**Run `update.sh` manually**

```bash
cd /path/to/smart-resume
./update.sh v1.4.0            # pull images for the target version (omit tag to resolve the latest GitHub release redirect)
./update.sh v1.4.0 --no-pull  # use images already present locally
```

The script locks `update-state/update.lock`, records the current `APP_VERSION`, the database container ID and the PostgreSQL volume name/CreatedAt, then backs up `.env`, `docker-compose.yml`, `docker/nginx/` and a `pg_dump --clean --if-exists` dump to `backup/pre-<tag>-<timestamp>/` (the latest 5 backups are kept). It changes only the `APP_VERSION=` line in `.env`, runs `docker compose pull` unless `--no-pull` is given, runs `docker compose up -d --no-build` (never `down -v`), recreates nginx so its upstreams resolve to the new backend/frontend containers, then verifies the database, backend `/actuator/health`, nginx `/health`, the proxied `/api/system/bootstrap` endpoint and frontend `/`, checks that the database container ID and PostgreSQL volume name/CreatedAt are unchanged, and writes `update-state/status.json`. On failure it restores `.env`, starts the previous version, refreshes nginx, waits for health and writes `rolled_back`; database data is not rolled back automatically.

**Host updater (Docker Compose sidecar / systemd timer fallback)**

Docker Compose deployments include the `smart-resume-updater` service configured in `docker-compose.yml`; it starts automatically with `docker compose up -d`. It mounts the Docker socket and the deployment directory, polls `update-state/request.json`, and launches a one-off job container with the same host path to run `updater/updater.sh --once`, which calls the same `update.sh` flow and cleans up the request.

If you do not use the Compose sidecar (for example when running the backend from source, or when you want to avoid granting Docker socket access), use the host systemd timer as a fallback:

```bash
sudo ./updater/install-systemd.sh --dry-run   # preview generated units
sudo ./updater/install-systemd.sh             # install and enable the 30s timer
```

The installer writes `smart-resume-updater.service` and `smart-resume-updater.timer`, creates `update-state/updater.installed` and makes `update-state` writable (`chmod 777`) by the backend container. Without systemd, use cron:

```cron
* * * * * cd /path/to/smart-resume && ./updater/updater.sh --once >> backup/updater.log 2>&1
```

**Restore a database backup (explicit and destructive)**

```bash
./update.sh --restore-db backup/pre-v1.4.0-20261216-100000/dump.sql.gz --yes
```

It first backs up the current database to `backup/pre-restore-<timestamp>.sql.gz`, stops the backend, restores the dump with `psql`, then starts the backend and waits for health. Without `--yes` interactive confirmation is required.

**Hard rules and limitations**

- Never run `docker compose down -v` and never delete the `postgres_data` volume.
- Do not move or rename the deployment directory and do not change the Compose project name.
- Updates only change the `APP_VERSION` line in `.env`; other `.env` values, SSL certificates, `docker-compose.override.yml` and local env files are preserved.
- Updates replace images only. If a new release changes `docker-compose.yml` or the Nginx templates, apply those changes manually before updating.
- `update-state/status.json` and `update-state/request.json` are stored in `update-state/`, mounted at `/app/update-state` in the backend container.
- Local verification was performed in an isolated temporary directory/project with non-conflicting ports; ARM64 images and the GitHub Actions workflow are left to CI (see `.trellis/tasks/12-16-online-update/report.md`).

**Release process (maintainers)**

1. Bump the version in `backend/pom.xml`, `frontend/package.json` and `browser-extension/package.json` (including lockfiles and the default `APP_VERSION` examples), then merge the change into `develop`.
2. Open and merge a release PR from `develop` to `master` (`Release vX.Y.Z`), then tag the release commit (`git tag v1.4.0 && git push origin v1.4.0`).
3. Pushing the tag triggers GitHub Actions: it builds and pushes the backend `amd64`/`arm64` images plus the multi-arch frontend image to GHCR, creates the backend `v1.4.0` multi-arch manifest, and automatically creates the GitHub Release with generated release notes once all image jobs succeed.

For detailed deployment instructions, see [Docker Deployment Guide](docker/README.md)

### Option B: One-command Script

From the project root:

```bash
./start.sh
```

The script checks Node.js and Java versions, installs frontend dependencies, builds the frontend, syncs `frontend/dist/` into the backend static resources, installs and builds the browser extension, builds the backend JAR, installs Playwright Chromium when missing, then starts the Vite frontend dev server and the backend server together.

The frontend is available at `http://localhost:5173` by default, and the backend is available at `http://localhost:8080`.

To build without starting the server:

```bash
./build.sh
```

### Option C: Development Mode

Start the backend:

```bash
cd backend
./mvnw spring-boot:run
```

Start the frontend in another terminal:

```bash
cd frontend
npm run dev
```

Then open the Vite URL shown in the terminal, usually `http://localhost:5173`.

The frontend uses `http://localhost:8080` by default. To point it to another backend:

```bash
cd frontend
echo 'VITE_API_BASE_URL=http://localhost:8080' > .env.local
npm run dev
```

## Browser Extension Usage

The BOSS Zhipin helper is a local Chrome/Edge extension. It reads the active BOSS job page, sends the extracted job details to your Smart Resume service, and can create an application record or AI cover letter from a selected resume.

### Build and Install

1. Start Smart Resume first, either with the one-command script or with the backend running at `http://localhost:8080`.
2. If you ran `./start.sh` or `./build.sh`, the extension has already been built at `browser-extension/dist`. To build only the extension manually:

```bash
cd browser-extension
npm install
npm run build
```

3. Open `chrome://extensions` or `edge://extensions`.
4. Enable developer mode.
5. Choose "Load unpacked" and select `browser-extension/dist`.

### Use on BOSS Zhipin

1. Open a BOSS Zhipin job page, such as `https://www.zhipin.com/web/geek/job*` or `https://www.zhipin.com/job_detail/*`.
2. Open the Smart Resume BOSS Helper extension.
3. On first use, enter the Smart Resume service URL, for example `http://localhost:8080`, and save it.
4. Sign in with your Smart Resume account.
5. Select a resume. The extension fills company, position, JD, salary, education, and work-duration notes from the current job page.
6. When switching between jobs in the same BOSS page, click "Refresh" in the extension before saving or generating.
7. Click "Save application" to create or reuse a BOSS application record, or click "Generate cover letter" to create an AI cover letter.
8. After a cover letter is generated, use the Job/Cover letter tabs to switch back and review or copy the generated letter again.

## First-time Use

1. Open the frontend in your browser.
2. Log in with the default admin account: username `admin`, password `admin123`.
3. Change the default password immediately from system settings.
4. Other users can register new accounts when public registration is enabled.

## AI Providers

AI features are configured from the application UI. The backend supports OpenAI-compatible endpoints, DeepSeek, and Ollama. These providers are used by resume chat, resume scoring, translation, interview generation, AI answer suggestions, and interview reports.

## PDF Export Notes

- Public share pages can be open or password-protected.
- Quick export runs fully in the browser and produces an image-based PDF.
- High-quality export runs on the backend with Playwright and Chromium and produces a real-text, ATS-friendly PDF.
- In development mode, high-quality export may return 503 until `frontend/dist/` has been built and copied into backend static resources.
- The frontend has a package-level guide in [frontend/README.md](./frontend/README.md).

## Friendly Links

- [linux.do](https://linux.do) - 上L站，学AI
- [Trellis](https://github.com/mindfold-ai/Trellis) - 本项目使用的 AI 开发工作流工具

## License

Smart Resume is licensed under the Apache License 2.0. See [LICENSE](./LICENSE) for the full text and [NOTICE](./NOTICE) for attribution details.
