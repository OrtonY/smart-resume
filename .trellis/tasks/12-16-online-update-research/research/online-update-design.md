# 在线版本更新（GitHub Release）可行性与实现方案

日期：2026-12-16
范围：研究，不改代码。

## 结论先行

**可以实现。** GitHub Release 作为"最新版本"来源、admin 在系统设置里看到"检查更新 / 有新版本 / 更新"按钮完全可行。真正的难点不是检查更新，而是**"更新"这一步如何在不动环境配置、不重装/不丢数据库的前提下安全完成**。按现有部署形态（Docker Compose），结论是：

- **可安全实现**，但"更新"必须满足四条硬约束：① 原地更新、不动部署目录与 Compose 项目名/数据卷；② 不覆盖 `.env`、SSL 证书、本地 `.env`/override、`backup/` 等本地配置；③ 数据库只做 Flyway 追加型迁移 + 更新前 `pg_dump` 备份；④ 更新后健康检查失败自动回滚。
- 建议分两阶段：
  - **阶段 1（低风险，建议先做）**：后端提供 admin-only 版本/检查更新 API；系统设置弹窗里加"版本更新"卡片（当前版本、`检查更新`按钮、发现新版本时显示版本号/日期/Release 链接 + `更新`按钮）；`更新`按钮先做"提示并引导执行主机侧 `./update.sh`"（或在有 host updater 时触发），主机侧 `update.sh` 负责备份→拉取→健康检查→失败回滚。
  - **阶段 2（可选，一键自动更新）**：加 GitHub Actions 在 tag 上构建并推送预构建镜像到 GHCR（多架构），Compose 用镜像 tag；加主机侧 updater（systemd timer 轮询请求文件）或 updater sidecar（docker socket / socket-proxy）让按钮真正触发更新并显示进度。

## 1. 现状盘点（已核对仓库）

| 项 | 现状 |
|---|---|
| 部署形态 | `docker-compose.yml`：`database`(postgres:17) + `backend`(本地 build 多阶段 Dockerfile) + `frontend`(本地 build Nginx 静态) + `nginx`(nginx:1.31 反向代理)；`deploy.sh` = `docker compose build` + `up -d` |
| 本地开发 | `start.sh`：构建前端 dist 放进 backend static，再 `java -jar`；本地 `.env` 在 `backend/src/main/resources/.env`、`frontend/.env.local` |
| 发布形态 | GitHub Releases 只有 tag + 说明（`v1.3.4` 等，**无资产、无 GitHub Actions workflow**）；版本号手工 bump：`backend/pom.xml`、`frontend/package.json`、`browser-extension/package.json` |
| 更新方式 | 目前无在线更新：手动 `git pull` + `./deploy.sh` |
| 数据 | 业务数据全在 PostgreSQL 命名卷 `postgres_data`（默认项目名 = 目录名，README 示例 `smart-resume_postgres_data`）；另 `backend_logs`、`maven_cache`、`nginx_logs` 卷；上传文件无独立目录（导出/简历在 DB） |
| 本地配置（gitignored） | 根 `.env`（DB 密码/端口/`TOKEN_SECRET`/`APP_DOMAIN`/HTTPS 等）、`docker-compose.override.yml`、`docker/nginx/ssl/*.pem/key/crt`、`backup/`、`frontend/.env.local`、`backend/src/main/resources/.env` |
| DB 初始化/迁移 | `docker/init-db/01-init.sql` 只在**空数据卷**首次启动执行；schema 由 Flyway 在 backend 启动时迁移（当前 V30，已在远程库实测 29→30） |
| 版本信息 | `/actuator/health` 可用；`/actuator/info` 为空、pom 未配 build-info；版本只在 `pom.xml`/`package.json` 里 |
| 系统设置 UI | 前端 `WorkspacePage` 中的 `WorkspaceSessionCard`（"系统设置"弹窗，admin 才看到注册开关/改密等）；`features/system/*`、i18n `system.json` |
| 健康检查 | database `pg_isready`；backend `/actuator/health`；nginx `/health`；compose `depends_on: condition: service_healthy` |

## 2. 数据/配置安全：风险与防线（对应 owner 最关心的问题）

| 风险 | 防线 |
|---|---|
| 数据卷被重建/改名 → 数据丢失 | 只在**原部署目录**原地更新（`git checkout vX.Y.Z` 或切换 `APP_VERSION` 镜像 tag）；**绝不 `docker compose down -v` / `docker volume rm`**；不动 Compose 项目名（当前默认=目录名，改目录/项目名会生成新卷）；`update.sh` 启动时记录并校验 `<project>_postgres_data` 卷 ID，更新前后必须一致，不一致立即中止 |
| `.env` 等环境配置被覆盖 | 更新流程不写 `.env`、`docker/nginx/ssl/`、`docker-compose.override.yml`、`frontend/.env.local`、`backend/src/main/resources/.env`、`backup/`；若新版本新增配置项，只"补缺不覆盖"（从 `.env.example` 追加缺失 key 并提示），且新 compose/nginx 模板必须向后兼容旧 `.env` 默认值；更新前把 compose/nginx 配置备份到 `backup/<version>/` |
| 数据库被重装/清空 | 更新只换应用镜像/代码，不删除也不重建 `postgres_data` 卷；`init-db` 只对空卷生效，不手动触发；schema 变更只走 Flyway 追加型迁移；**更新前自动 `pg_dump`**（`docker compose exec -T database pg_dump -U $DB_USER $DB_NAME`，存 `backup/pre-vX-<ts>.sql.gz`，保留 N 份） |
| 更新后启动失败 | 更新后等待并校验：database `pg_isready`、backend `/actuator/health` UP、nginx `/health` 正常 + 登录/核心 API smoke（如 admin 登录 + `/api/system/session`）；失败则**自动回滚**到上一版本（镜像/代码 tag 切回 + `docker compose up -d`，卷不变）；仅当新迁移与旧版本不兼容时才用 `pg_dump` 恢复（正常回滚不还原 DB，避免丢失更新窗口内新增数据） |
| 迁移导致旧版本无法回滚 | 迁移遵循 expand-contract：一次发布只做兼容型变更（加列/加表/加索引），破坏性变更分两次发布；回滚前先判断 Flyway 版本与旧代码兼容性，不兼容再恢复 dump（回滚窗口内数据会回到备份点，需提示 admin） |
| 网络/限流导致检查更新失败 | 后端 server-side 调 GitHub API（浏览器不直接调，避免 CORS/限流）；可配置 repo、可选 token（只放服务端 env）、超时（3-5s）、缓存（10-30 分钟）；失败时只显示"检查更新失败，请稍后重试"，不触发任何自动更新；版本比较用 semver，忽略 pre-release（可配置） |
| 安全（越权/注入） | 版本/更新接口全部要求 `admin=true`（复用 `CurrentUserContext` + 现有 token 拦截器）；`repo`/标签/镜像来源由服务端配置决定，UI 不能传任意 URL/命令；tag 校验 `^v\d+\.\d+\.\d+$`；更新操作写审计日志；"检查更新"永不自动触发更新，更新必须 admin 二次确认 |

## 3. 实现设计

### 3.1 版本来源
- 后端：在 `spring-boot-maven-plugin` 加 `build-info`（或读 `Implementation-Version`），暴露 `GET /api/system/version`（当前版本、构建时间、git commit）或填 `/actuator/info`。前端也可打包时注入版本，但统一由后端返回最一致。
- 最新版本：`GET https://api.github.com/repos/OrtonY/smart-resume/releases/latest`（可配置 `UPDATE_GITHUB_REPO`、`UPDATE_GITHUB_TOKEN`）。返回 `tag_name`、`name`、`published_at`、`body`（release notes）、`html_url`、`assets`。
- 比较：semver 比较当前版本 vs 最新 tag；若最新 > 当前 → 有新版本；否则已是最新。缓存结果避免限流。

### 3.2 后端 API（admin-only）
- `GET /api/system/version` → `{version, buildTime, commit}`（登录即可看当前版本；更新检查仅 admin）。
- `GET /api/system/update/check?force=false` → `{currentVersion, latestVersion, updateAvailable, releaseName, releaseNotes, releaseUrl, publishedAt, checkedAt, error}`。
- `POST /api/system/update/request`（仅当启用 host updater 时）→ 写入更新请求（版本号、请求人、时间）到共享文件/卷，返回请求 ID；
- `GET /api/system/update/status` → 更新任务状态（idle/requested/backing_up/pulling/switching/verifying/rolling_back/succeeded/failed + 日志摘要），供 UI 轮询。
- 若不启用自动执行：`POST /api/system/update/request` 返回模式与提示（如"请管理员在主机执行 `./update.sh v1.4.0`"），UI 展示复制命令。

### 3.3 前端（系统设置弹窗，admin 可见）
- 新增"版本更新"卡片：当前版本、`检查更新`按钮；点击后展示"已是最新版本"或"发现新版本 vX.Y.Z（发布时间）"+ Release 链接 + `更新`按钮。
- `更新`按钮：确认对话框（说明"将备份数据库并重启应用，期间短暂不可用；不会改动 .env/数据库数据"）→ 调用 request；有 updater 时轮询状态并显示进度/结果；无 updater 时显示主机执行命令与文档链接。
- 非 admin 不显示该卡片和接口（后端也强制 admin 校验）。
- i18n：`zh-CN`/`en-US` 的 `system.json` 同步新增文案。

### 3.4 更新介质（关键决策）
- **方案 A（推荐）：GitHub Actions + GHCR 预构建镜像**
  - 新增 release workflow：tag `v*` 时构建 `backend`、`frontend` 多架构（x86/arm64）镜像并推送 `ghcr.io/ortony/smart-resume-backend:<version>` / `-frontend:<version>`；可同时把镜像 digest/名称写入 Release 资产或说明。
  - Compose：backend/frontend 从 `build:` 改为可配置 `image: ghcr.io/...:${APP_VERSION}`（保留本地 `build` 供开发：可用 override 文件）；`.env.example` 增 `APP_VERSION=1.3.4`、`IMAGE_REGISTRY` 等。
  - 更新 = 把 `.env` 的 `APP_VERSION`（或 compose 镜像 tag）切到新版本 → `docker compose pull` → `docker compose up -d`（不要 `-v`）。不碰源码/构建工具，服务器无需 Maven/Node，耗时短、可回滚（切回旧 tag + `up -d`）。
- **方案 B（无 CI 的备选）：沿用源码构建**
  - Release 上传源码包，或 `update.sh` 用 `git fetch --tags && git checkout vX`；原地 `docker compose build && up -d`。数据安全同样可控（不碰 `.env`/卷），但构建慢（Maven+Node 数分钟~十几分钟）、依赖网络、失败风险更高。适合暂不引入 CI 的过渡期。

### 3.5 主机侧 `update.sh`（阶段 1 的核心，必须安全）
流程（示例逻辑）：
1. 前置检查：在部署根目录、`.env` 存在、记录 `docker compose ps` 与 `docker volume inspect`（postgres 卷三要素）当前状态；目标 tag 必须存在对应 Release；校验 tag 格式。
2. 备份：`backup/<ts>-pre-vX/` 保存 `.env`、`docker-compose.yml`、`docker/nginx/`（含 ssl）；`pg_dump` 到 `backup/`（gzip）；记录当前版本/镜像 tag。
3. 切换：方案 A 改 `.env` 的 `APP_VERSION`（仅这一行，或由 `--version` 生成 env 覆盖文件）；`docker compose pull`；`docker compose up -d`（**不带 `-v`**，只重建变更的服务；不重建 database）。
4. 校验：等待 database `pg_isready`、backend `/actuator/health` UP、nginx `/health`；等待 backend 日志出现 Flyway "Successfully applied"。可选 admin API smoke。
5. 失败回滚：恢复 `.env`/compose/nginx 备份（若被改）+ 切回旧版本 → `docker compose up -d`；如果 Flyway 迁移已应用且旧版本无法启动（兼容性错误），再从 pg_dump 恢复数据库后启动旧版本；输出失败原因与备份路径。成功：保留备份，提示清理策略（保留最近 N 份）。
6. 脚本不自动删除任何卷；不 `down -v`；不覆盖 `.env` 已有值；不重建 database 服务。

### 3.6 阶段 2：一键自动更新的两种落地
- **host updater（推荐，权限最小）**：主机安装 systemd timer（每 30-60s）或常驻小脚本，监听共享卷/文件中的"更新请求"（backend 的 `POST /api/system/update/request` 写入），调用同一 `update.sh`，把状态写回供 API 读取。无需给任何容器 docker socket 权限。
- **updater sidecar**：单独容器（profile `updater`）持有 docker socket（建议经过 docker-socket-proxy 只开必要 API）+ 挂载项目目录，接收请求并执行 compose 切换；UI 可实时显示进度。安全边界更大，需谨慎。
- 若不做阶段 2：`更新`按钮只展示 Release 链接与 `./update.sh vX.Y.Z` 命令（最安全，要求管理员有主机权限）。

## 4. 风险评估与前提

- **前提**：部署是 Docker Compose（当前发布方式）；若是 `start.sh` 本地开发部署，则流程不同（更新 jar/dist + 重启进程，不建议做自动更新，也不适合生产）。
- **项目名/目录名风险（需注意）**：当前 Compose 未设置显式项目名，默认项目名=部署目录名（README 示例卷名 `smart-resume_postgres_data`）。更新必须原地进行，**不要重新 clone 到新目录**；若未来想固定项目名，需要单独做数据卷迁移方案（先验证现有卷名，再 `external: true` 或迁移），不能随机改。
- **短暂停服**：backend/frontend 单实例重启，更新期间会有几秒到几十秒 502/不可用；数据库不需要停（除非回滚恢复 dump）。可接受窗口内执行。
- **镜像/网络**：GHCR 在部分网络环境可能慢/被墙；脚本应有重试/超时/手动预拉取选项；也可配置镜像仓库地址。
- **GitHub API**：未认证 60 次/小时/IP；缓存 + 可选 token；服务器若无法访问 api.github.com 需代理（可配置）或退化为"仅查看 Release 链接"。
- **版本/构建信息**：需要给后端加 build-info（或读 manifest），否则当前版本不可靠；同时确认前端版本显示一致。
- **Flyway 迁移策略**：建立"追加兼容、破坏性两阶段"约定并写入规范；更新前 dump 是最后保险。
- **未验证项**：本机没有运行中的 Docker 环境（daemon 未启动），方案需在部署主机上做一次真实演练：v1.3.4 → 模拟 v1.4.0（含一次新增迁移）验证 `.env`/SSL 未变、卷 ID 未变、数据行数/内容不变、健康检查/回滚正常。

## 5. 建议的验收/演练清单（实现阶段）

1. 检查更新：admin 登录 → 系统设置 → 当前版本正确；点击"检查更新"显示最新 Release（或"已是最新"）；非 admin 看不到卡片、直接调接口 403。
2. 正常升级：v1.3.4 → v1.4.0：执行 `update.sh`，验证只 recreates backend/frontend（database 未重建）、`.env` 内容未变、SSL 可用、Postgres 卷 ID 不变、已有数据条数不变、Flyway 迁移成功、health UP、admin 登录成功。
3. 失败回滚：故意让新版本健康检查失败（或新镜像拉取失败）→ 自动回滚到 v1.3.4，服务可用、数据未丢。
4. 配置兼容：新版本新增 `.env` 键时旧 `.env` 缺失 → 默认值可用，不覆盖已有值。
5. 离线/限流：断网或 GitHub 限流时"检查更新"优雅失败，不影响系统其他功能。

## 6. 待 owner 决策

1. 部署环境是否为 Docker Compose（Linux 主机），是否需要同时支持 x86_64/arm64？
2. 是否接受引入 GitHub Actions + GHCR 预构建镜像（方案 A，推荐）？还是希望零 CI、沿用源码构建（方案 B）？
3. "更新"按钮期望：a) 点击后主机 updater 自动完成（需要主机侧 systemd timer / updater 配置）；b) 点击后弹出/复制 `./update.sh` 命令，由管理员在主机执行；c) 只显示"有新版本"和 Release 链接，不提供更新按钮？
4. 更新前自动 `pg_dump` 备份到 `backup/` 并保留几份？是否允许更新窗口短暂停服？
5. 是否支持私有仓库 token / 自定义 GitHub 镜像源配置？
