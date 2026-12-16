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
