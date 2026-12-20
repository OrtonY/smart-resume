# Journal - orton (Part 2)

> Continuation from `journal-1.md` (archived at ~2000 lines)
> Started: 2026-05-29

---



## Session 60: Invalidate deleted snapshot share links

**Date**: 2026-05-29
**Task**: Invalidate deleted snapshot share links
**Branch**: `codex/resume-share-snapshot-hash`

### Summary

Added hash-aware snapshot sharing, soft-delete snapshot handling, invalid share target state, frontend invalid/disabled distinction, and migration support for invalid snapshot share targets.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `d6295ae` | (see git log) |
| `9c8ab9a` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete

## Session 61: Physical delete AI history

**Date**: 2026-05-29
**Task**: Physical delete AI history
**Branch**: `codex/physical-delete-ai-history`

### Summary

Implemented physical delete flows for resumes and interviews with associated AI history cleanup and UI actions.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `be53a55` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 62: Implement AI chat style modes (savage & sarcastic)

**Date**: 2026-05-29
**Task**: Implement AI chat style modes (savage & sarcastic)
**Branch**: `feat/resume-ai-chat-style-modes`

### Summary

Added per-conversation style selector with savage/sarcastic personas, backend enum + migration + prompt map, frontend segmented control, i18n, and unit tests.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `ca38831` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 63: 简历投递台 CRUD with mobile and view support

**Date**: 2026-05-30
**Task**: 简历投递台 CRUD with mobile and view support
**Branch**: `feat/job-applications`

### Summary

Implemented job application tracker: backend CRUD APIs with physical delete, frontend page with desktop table + mobile card list, create/edit/view modals, workspace navigation, i18n. Mobile modal height capped to prevent page stretch.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `d991bee` | (see git log) |
| `8814194` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 64: Resume DOCX export

**Date**: 2026-05-31
**Task**: Resume DOCX export
**Branch**: `feature/docx-export`

### Summary

Implemented DOCX export layout routing for the three resume templates, fixed date and personal info rendering in DOCX output, and added frontend wording for the Word export notice.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `6dbc695` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 65: Resume text rewrite finish

**Date**: 2026-05-31
**Task**: Resume text rewrite finish
**Branch**: `codex/bullet-ai-rewrite`

### Summary

Added AI rewrite for resume text spans across personal summary, education highlights, work experience, and project descriptions; preview-first apply flow with selection-or-full-text behavior.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `242b709` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 66: Optimize DOCX resume export layout

**Date**: 2026-06-01
**Task**: Optimize DOCX resume export layout
**Branch**: `codex/optimize-docx-export-format`

### Summary

Compared exported PDF and DOCX samples, then fixed DOCX masthead layout, avatar embedding, age display, and timeline field positioning for the resume templates.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `537a0c9` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 67: Release v1.1.2

**Date**: 2026-06-01
**Task**: Release v1.1.2
**Branch**: `codex/finish-release-1-1-2`

### Summary

Released Smart Resume v1.1.2: bumped frontend/backend versions, merged release PRs, created tag v1.1.2, and published GitHub Release with backend-1.1.2.jar.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `acab376` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 68: JSON import/export

**Date**: 2026-06-01
**Task**: JSON import/export
**Branch**: `codex/json-import-export`

### Summary

Added JSON import/export for resumes, including lightweight JSON export from visible sections, unified template catalog JSON import, and backend parsing that keeps missing modules visible as empty data under the default layout.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `16cd0b8` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 69: Resume translation workflow

**Date**: 2026-06-01
**Task**: Resume translation workflow
**Branch**: `codex/resume-translation`

### Summary

Implemented editor-driven Chinese/English resume translation with backend AI structured output, copy/overwrite flows, conservative normalization, avatar stripping for AI prompts, tests, and code-spec updates.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `b8b1d25` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 70: Optimize mobile resume JD heatmap

**Date**: 2026-06-02
**Task**: Optimize mobile resume JD heatmap
**Branch**: `codex/resume-jd-heatmap-eval`

### Summary

Added resume JD heatmap scoring and optimized the mobile heatmap rendering path with lightweight score bars, mobile requirement pagination, and detail toggles to avoid Drawer scroll freezes.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `233f963` | (see git log) |
| `8c548b5` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 71: Optimize resume score rendering

**Date**: 2026-06-03
**Task**: Optimize resume score rendering
**Branch**: `codex/optimize-resume-score-rendering`

### Summary

Refactored resume score rendering to reduce layout pressure, restore reliable modal/drawer internal scrolling, replace heavy scoring visuals with lightweight markup, and document trace-backed findings.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `8aae96b` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 72: Frontend responsive layout fixes

**Date**: 2026-06-03
**Task**: Frontend responsive layout fixes
**Branch**: `codex/frontend-responsive-layout`

### Summary

Fixed mobile AI chat toolbar/context layout, restored scroll behavior for chat history, constrained share details content scrolling, and moved mobile retention help tooltip out of the drawer layout flow.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `ce56489` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 73: Refresh bilingual README screenshots

**Date**: 2026-06-03
**Task**: Refresh bilingual README screenshots
**Branch**: `codex/rewrite-readme-screenshots`

### Summary

Rewrote English and Chinese README files to use the new web and mobile screenshot directories, included all 44 screenshots, and removed obsolete root docs screenshots.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `060bee2` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 74: Release v1.2.0

**Date**: 2026-06-03
**Task**: Release v1.2.0
**Branch**: `codex/finish-release-1.2.0`

### Summary

Published Smart Resume v1.2.0: bumped backend/frontend versions, verified frontend/backend builds and tests, merged release PRs, tagged v1.2.0, and created the GitHub Release.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `d576276` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 75: Add cover letter generation

**Date**: 2026-06-03
**Task**: Add cover letter generation
**Branch**: `codex/cover-letter-generation`

### Summary

Implemented persisted AI cover letter generation from the resume editor with optional application linkage, editable history, backend API/storage/tests, frontend modal/i18n, and code-spec documentation.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `33fe5f8` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 76: Interview question bank

**Date**: 2026-06-04
**Task**: Interview question bank
**Branch**: `codex/interview-question-bank`

### Summary

Added user-managed interview question banks with backend CRUD/sampling integration and responsive frontend management flows.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `f8d178a` | (see git log) |
| `2beb8d8` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 77: Validate job application resume ownership

**Date**: 2026-06-05
**Task**: Validate job application resume ownership
**Branch**: `codex/boss-browser-extension`

### Summary

Enforced per-user resume ownership when creating or updating job applications, hid cross-user resume titles in responses, and added service regression tests for cross-user resume rejection.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `4cf75d3` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 78: Add friendly links

**Date**: 2026-06-05
**Task**: Add friendly links
**Branch**: `codex/add-friendly-links`

### Summary

Added friendly links to the English and Chinese READMEs and clarified the Trellis description.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `d254cea` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 79: Release v1.3.0

**Date**: 2026-06-05
**Task**: Release v1.3.0
**Branch**: `codex/release-v1-3-0`

### Summary

Prepared Smart Resume v1.3.0 release version updates across backend, frontend, browser extension, and build/start scripts; release tag and master promotion are already present remotely.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `1526509` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 80: Release v1.3.1

**Date**: 2026-06-16
**Task**: Release v1.3.1
**Branch**: `release/v1.3.1`

### Summary

Bump version to 1.3.1 in backend, frontend, browser extension, and build scripts

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `1be35e9` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 81: 修复模板 i18n 对象渲染错误

**Date**: 2026-06-16
**Task**: 修复模板 i18n 对象渲染错误
**Branch**: `develop`

### Summary

修复 v1.3.2 版本中 name/summary/category 字段支持 i18n 对象导致的 React error #31。更新类型定义支持 LocalizedField，添加辅助函数处理字符串和对象两种格式，修复所有显示和编辑组件。确保内置模板支持多语言显示，自定义模板保持字符串格式。

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `549ba42` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 82: Support configurable nginx domain

**Date**: 2026-06-27
**Task**: Support configurable nginx domain
**Branch**: `codex/support-app-domain-nginx`

### Summary

Support changing the deployed domain through .env and Docker Compose nginx template rendering.

### Main Changes

- Added APP_DOMAIN-driven nginx templates so server_name is rendered from Docker environment.
- Added HTTPS template selection through the nginx entrypoint while keeping HTTP deploys working by default.
- Verified docker compose config and nginx -T render APP_DOMAIN into the final nginx config.


### Git Commits

| Hash | Message |
|------|---------|
| `7f6bd8d` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 83: Docker 后端镜像双架构支持（PR #74）

**Date**: 2026-12-16
**Task**: Docker 后端镜像双架构支持（PR #74）
**Branch**: `feature/arm64-support`

### Summary

后台 Docker 基础镜像通过 DOCKER_IMAGE_ARCH（默认 x86）在 x86_64 原镜像与 arm64 temurin 镜像间切换；compose 传 target；补充 README/docs；更新 PR #74 并归档任务。

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `e3d6812` | (see git log) |
| `bbd84a8` | (see git log) |
| `2720455` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 84: 后端升级 Spring Boot 4.2 + Spring AI 2.1（PR #75）

**Date**: 2026-12-16
**Task**: 后端升级 Spring Boot 4.2 + Spring AI 2.1（PR #75）
**Branch**: `feature/spring-boot-4-spring-ai-2-upgrade`

### Summary

升级到 Spring Boot 4.2.0 + Spring AI 2.1.0，移除未用的 Spring AI Alibaba BOM；Jackson 2→3、springboot4-dotenv、MyBatis-Flex Boot4 starter、Flyway starter；Spring AI 2.1 provider/记忆适配并改用标准 chat memory schema（V30 迁移加 sequence_id），远程库应用并验证；新增 backend 规范文档并归档任务。

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `9341b49` | (see git log) |
| `5188816` | (see git log) |
| `9a29cc5` | (see git log) |
| `15045a0` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 85: 在线版本更新：检查更新 + 安全更新流程（PR #76）

**Date**: 2026-12-16
**Task**: 在线版本更新：检查更新 + 安全更新流程（PR #76）
**Branch**: `feature/online-update`

### Summary

实现阶段1+阶段2：后端 build-info + admin-only 更新检查/请求/状态接口；前端系统设置 admin 版本更新卡片；Compose 用 GHCR 预构建镜像 tag + release-images workflow（x86/arm64）；update.sh（备份 .env/nginx/ssl + pg_dump、仅改 APP_VERSION、pull + up -d --no-build、健康与数据卷校验、失败回滚、--restore-db）；updater systemd/cron；隔离 Docker 演练通过；新增规范并归档任务。

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `81fafc8` | (see git log) |
| `3eb6810` | (see git log) |
| `885144e` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 86: Update check via releases/latest redirect, rate-limit backoff, and update card layout

**Date**: 2026-12-16
**Task**: Update check via releases/latest redirect, rate-limit backoff, and update card layout
**Branch**: `feature/update-redirect-rate-limit-ui`

### Summary

Switched backend SystemUpdateService and update.sh from the GitHub REST releases API to parsing the Location header of GET https://github.com/<repo>/releases/latest (301/302/303/307/308, relative/absolute paths); removed GitHub token/api-base config in favor of SMART_RESUME_UPDATE_WEB_BASE_URL. Added in-memory rate-limit window honoring Retry-After (seconds/HTTP-date) and x-ratelimit-reset with 60s fallback, returning cached results or 429 while limited (force included). Moved single-line update check alerts beside the Check for Updates button with matching 32px height. Updated SystemUpdateServiceTest (148 backend tests total), README/docs and .trellis/spec/backend/online-update.md.

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `d182ab2` | (see git log) |
| `0208fc4` | (see git log) |
| `c41ac2e` | (see git log) |
| `6e63d5f` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete

## Session 87: RAG 知识库 MVP（Embedding + 代码/文档摄取 + 简历对话接入）

**Date**: 2026-12-16
**Task**: 12-16-rag-knowledge-base
**Branch**: `feature/rag-knowledge-base`

### Summary

Implemented the RAG MVP from the confirmed design: Ollama/OpenAI embedding configuration, pgvector/pg_trgm knowledge tables (V31), safe zip code ingestion with JavaParser/heuristic/window chunking, document ingestion with PDFBox fallback, async jobs, hybrid RRF retrieval, resume-chat knowledge modes (AUTO classifier + heuristic fallback), SSE `sources`, and the knowledge page + AI configuration embedding tab. Verified against the real Ollama `qwen3-embedding:0.6b` (1024-dim) by importing the current smart-resume source (424 files, 3811 chunks, all embedded) and Markdown document retrieval. Full backend tests, frontend build/lint passed.

### Main Changes

- Backend `com.smartresume.knowledge` module + `V31__rag_knowledge_base.sql`, AI config embedding columns/endpoint, `AiAgentService` context injection + sources event, Docker/Nginx pgvector + upload/volume wiring.
- Frontend knowledge feature module/page, router/sidebar entry, AI config embedding tab, chat KB selector/mode/source cards, i18n.
- Spec: `.trellis/spec/backend/knowledge-base-rag.md`; verification: `.trellis/tasks/12-16-rag-knowledge-base/research/verification-report.md`.

### Testing

- [OK] `mvn -q test` (backend, full suite)
- [OK] `npm run build` / `npm run lint` (frontend)
- [OK] Real Ollama embedding, code zip import + pgvector/trigram retrieval, lexical fallback, Markdown doc upload/reindex/delete, FORCE/AUTO chat SSE sources

### Status

[OK] **Completed (uncommitted)** — awaiting owner confirmation for commit/push per Trellis commit gate.

### Next Steps

- Review diff, then commit on `feature/rag-knowledge-base` and open PR to `develop` via `/finish-work` or owner.

## Session 88: AI 配置表单优化（API Key 回填 / Embedding 表单 / 获取模型）

**Date**: 2026-12-17
**Task**: 12-16-rag-knowledge-base
**Branch**: `feature/rag-knowledge-base`

### Summary

GET `/api/ai/configuration` now returns the owner's real `apiKey` and `embeddingApiKey`; both chat and embedding settings forms prefill them on reopen so "fetch models" works immediately. Embedding tab now shows current values inside the form (both forms stay mounted), adds its own fetch-models button, and removes the top status Alert plus the Clear Embedding button. Full backend tests (185) and frontend build/lint pass; runtime verified model fetch with returned keys for DeepSeek and Ollama.

### Testing

- [OK] `mvn -q test` (185 tests, 0 failures/errors)
- [OK] `npm run build` / `npm run lint`
- [OK] Admin GET config returns keys; `/api/ai/models` returns `deepseek-flash` and `qwen3-embedding:0.6b` using the returned values.

## Session 89: PRD 第 10 点补全（内置 MinerU / GPU / 外部数据库与 MinerU / update.sh）

**Date**: 2026-12-17
**Task**: 12-16-rag-knowledge-base
**Branch**: `feature/rag-knowledge-base`

### Summary

Completed PRD point 10: default Compose now includes a CPU MinerU 3.4.5 sidecar (built from docker/mineru/Dockerfile, internal-only, `backend=pipeline`), with a GPU override (`gpus: all`, cuda by default) and external-MinerU / external-PostgreSQL override files. Added PostgreSQL extension/permission preflight via FlywayMigrationStrategy. update.sh detects external DB, skips container/volume validation and uses pg_dump/psql through the connection string; COMPOSE_FILE can be kept in .env. Docs/NOTICE updated.

### Testing

- [OK] `mvn -q test` (192 tests, 0 failures/errors; includes new MinerU request/fallback tests and DB preflight tests)
- [OK] Docker Compose config for default, external-db, external-mineru, combined, and GPU+mock external-db
- [OK] `bash -n update.sh`; Git Bash harness confirms internal/external DB detection
- [OK] Runtime started against dev PostgreSQL; external MinerU stub upload → READY/FULL and stub saw `backend=pipeline`
- Caveat: Docker daemon unavailable; actual MinerU image build/container/GPU and update.sh Docker-tool paths were not executed here.

## Session 90: Simplify external DB / MinerU switching to pure .env

**Date**: 2026-12-17
**Task**: 12-16-rag-knowledge-base

### Summary

Removed docker-compose.external-db.yml / docker-compose.external-mineru.yml. Built-in database/mineru now use interpolated profiles: `profiles: ["${SMART_RESUME_DB_URL:+external-db-configured}"]` / `["${SMART_RESUME_MINERU_BASE_URL:+external-mineru-configured}"]`; empty variable keeps the built-in service, a set variable automatically skips it. Backend DB/MinerU env uses nested defaults so setting only SMART_RESUME_DB_URL (etc.) in .env is enough. update.sh detects external DB from `docker compose config --services`; only optional GPU override and its COMPOSE_FILE note remain. Docs/.env.example updated.

### Testing

- [OK] `docker compose config --services` matrix: default all; DB URL only removes database; MinerU URL only removes mineru; both leave backend/frontend/nginx; GPU override still outputs gpus + cuda.
- [OK] Nested default interpolation verified for internal DB connection and external overrides.
- [OK] `bash -n update.sh`; Git Bash harness with SMART_RESUME_DB_URL set confirms external detection through effective Compose services.

## Session 91: CPU/GPU also switched purely from .env

**Date**: 2026-12-17
**Task**: 12-16-rag-knowledge-base

### Summary

Removed the last override file (`docker-compose.mineru-gpu.yml`) and the COMPOSE_FILE export from update.sh. Compose services now use static profiles: database `db-internal`, CPU `mineru` `cpu`, GPU `mineru-gpu` `cuda` (same build, `gpus: all`, `MINERU_DEVICE_MODE=cuda`, network alias `mineru`). `.env` gets `MINERU_DEVICE_MODE=cpu|cuda` plus a computed `COMPOSE_PROFILES` line derived from SMART_RESUME_DB_URL / SMART_RESUME_MINERU_BASE_URL / MINERU_DEVICE_MODE; .env.example includes both and local root .env was safely appended. Backend `depends_on` is optional for database, mineru, mineru-gpu. Docs updated; existing .env upgrades need the two lines.

### Testing

- [OK] `docker compose config --services` matrix via --env-file: cpu → database+mineru; cuda → database+mineru-gpu with gpus all + device cuda; external DB removes database; external MinerU removes both mineru services; combos verified.
- [OK] Actual root .env (with appended lines) config selects database+mineru CPU.
- [OK] `bash -n update.sh`; update.sh external detection via `dc config --services` still relies on the derived COMPOSE_PROFILES (no COMPOSE_FILE code).


## Session 92: RAG knowledge base MVP: wrap-up, archive and PR

**Date**: 2026-12-17
**Task**: RAG knowledge base MVP: wrap-up, archive and PR
**Branch**: `feature/rag-knowledge-base`

### Summary

Committed the complete RAG knowledge base MVP (backend, frontend, deployment config, docs/spec), removed superseded research tasks, archived 12-16-rag-knowledge-base and 12-16-rag-research, and pushed feature/rag-knowledge-base for a PR into develop.

### Main Changes

- Backend: `com.smartresume.knowledge` module, Ollama/OpenAI embedding config, V31 pgvector/pg_trgm migration, document/code ingestion, hybrid RRF retrieval, chat knowledge modes + SSE sources, tests (60 files).
- Frontend: knowledge base management page/components, router/sidebar entry, AI config embedding tab, chat KB selector/mode/source cards, i18n (23 files).
- Deploy: pgvector database image, CPU/GPU MinerU sidecar, env-driven Compose profiles, nginx upload limits, update.sh external DB support (7 files).
- Docs/Spec: README/README.zh-CN/NOTICE/docker README and `.trellis/spec/backend/knowledge-base-rag.md`.
- Task bookkeeping: removed obsolete evaluation research tasks; archived `12-16-rag-knowledge-base` and `12-16-rag-research` under `.trellis/tasks/archive/2026-12/`.


### Git Commits

| Hash | Message |
|------|---------|
| `023ec66` | (see git log) |
| `2f4fffd` | (see git log) |
| `e8d1c8f` | (see git log) |
| `2c0b2ed` | (see git log) |
| `b6f2068` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 93: 知识库与 AI 配置体验优化

**Date**: 2026-12-17
**Task**: 知识库与 AI 配置体验优化
**Branch**: `feature/knowledge-base-ux-polish`

### Summary

完成 6 项体验优化：AI 模型列表 Popover、检索测试弹窗内滚动、重建索引清空旧 errorMessage、上传弹窗固定 footer 与内联错误、详情文件查看（CODE 左目录右代码/DOCUMENT 提取文本）、多知识库紧凑卡片网格；同时修复 MinerU 镜像缺少 six 依赖。新增知识内容只读接口与单测，前后端检查全部通过。

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `86735f8` | (see git log) |
| `b180444` | (see git log) |
| `f0605a0` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 94: 在线更新自动执行与知识库交互优化

**Date**: 2026-12-18
**Task**: 在线更新自动执行与知识库交互优化
**Branch**: `feature/update-ux-upload`

### Summary

Docker Compose 新增 updater sidecar 自动执行在线更新并发布多架构镜像；版本更新卡片改为小图标 Popover；知识库上传弹窗两段式布局、卡片操作栏紧凑化、任务状态改为构建文案与完成提示，详情弹窗按类型互斥显示文件/文档列表。

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `eab8ec4` | (see git log) |
| `8a4ecb6` | (see git log) |
| `1f8a10d` | (see git log) |
| `9a91f88` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete


## Session 95: 向量知识库最佳实践调研与 RAG 知识库优化

**Date**: 2026-12-20
**Task**: 向量知识库最佳实践调研与 RAG 知识库优化
**Branch**: `feature/vector-kb-optimization`

### Summary

完成向量知识库最佳实践调研与落地：V32 按维度 HNSW 部分表达式索引 + 过滤 ANN 迭代扫描/ef_search；检索增加相似度下限、短语加权、去重与同源上限、查询向量 LRU 缓存；修复 Markdown 围栏与长块句边界切分；代码库重建索引按 sha256 增量并清理旧模型向量；后端全量测试通过。

### Main Changes

(Add details)

### Git Commits

| Hash | Message |
|------|---------|
| `27b22dd` | (see git log) |
| `16c0bd2` | (see git log) |
| `8e1200c` | (see git log) |

### Testing

- [OK] (Add test results)

### Status

[OK] **Completed**

### Next Steps

- None - task complete
