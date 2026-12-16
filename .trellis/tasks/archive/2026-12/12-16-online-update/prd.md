# 在线版本更新：阶段 1（检查更新 + update.sh）+ 阶段 2（GHCR 预构建镜像 + 主机 updater）

## 背景
owner 同意研究方案（`.trellis/tasks/12-16-online-update-research/research/online-update-design.md`）的阶段 1 + 阶段 2：
- admin 登录后系统设置可见"检查更新 / 有新版本 / 更新"；
- GitHub Release 作为版本源；
- 硬约束：更新不能修改当前环境配置（除受控的版本项外）、不能重装/丢失数据库、不能导致启动失败；失败可回滚；
- x86_64 与 arm64 都要支持；本地有 Docker 可用于验证（无 arm64 环境可只实测 x86），验证后删除自建镜像/容器/卷，**不得动已有的 smart-resume_* 容器/卷/镜像**。

## 交付物
1. **后端**
   - build-info（当前版本可读，如 `spring-boot-maven-plugin` `build-info`）。
   - admin-only API：
     - `GET /api/system/update/version`（或含在 check 中）→ 当前版本/构建时间。
     - `GET /api/system/update/check?force=false` → 服务端请求 GitHub `releases/latest`（repo/token/api-base 可配），semver 比较，返回当前/最新、是否可更新、release 名称/说明/链接/发布时间、checkedAt、cached、mode（updater|manual）；超时/网络/限流优雅返回错误，不影响系统；结果缓存（可配 TTL，默认 10 分钟；`force=true` 跳过缓存）。
     - `POST /api/system/update/request` `{version}` → 校验 tag（`^v\d+\.\d+\.\d+$`）且须等于最新 release；updater 模式写 `update-state/request.json`；manual 模式不写，返回 `command: "./update.sh vX.Y.Z"`。
     - `GET /api/system/update/status` → 读取 `update-state/status.json` + 待处理请求 + mode。
   - 非 admin 调 update 接口返回 403（复用 `CurrentUserContext.requireAdmin()`）。
   - 配置项（application.yml + 环境变量）：`SMART_RESUME_UPDATE_GITHUB_REPO`(默认 `OrtonY/smart-resume`)、`SMART_RESUME_UPDATE_GITHUB_TOKEN`(可选)、`SMART_RESUME_UPDATE_API_BASE_URL`(默认 `https://api.github.com`)、`SMART_RESUME_UPDATE_STATE_DIR`(默认 `./update-state`；compose 里 `/app/update-state`)、`SMART_RESUME_UPDATE_CACHE_MINUTES`(默认 10)、`SMART_RESUME_UPDATE_TIMEOUT_SECONDS`(默认 5)。updater 模式判定：state 目录存在 `updater.installed` 标记文件（可用 `SMART_RESUME_UPDATE_UPDATER_ENABLED=true|false` 覆盖）。
   - 单测：semver 比较、check 成功/无更新/网络失败/缓存、request 校验与 manual/updater 模式、status 读取、admin 鉴权（按项目现有测试风格）。
2. **前端**（系统设置弹窗，仅 admin 可见）
   - 新增"版本更新"卡片/组件：当前版本、`检查更新`按钮、结果（已是最新 / 发现新版本 vX.Y.Z + 发布时间 + release notes 纯文本 + Release 链接）、`更新`按钮 + 二次确认（说明会备份数据库并重启应用、不动 .env 其他配置与数据库数据）。
   - updater 模式：提交请求并轮询 status 显示进度/结果；manual 模式：展示可复制的 `./update.sh vX.Y.Z` 命令与说明。
   - 非 admin 不渲染；接口 403 时优雅处理；i18n zh-CN/en-US（system.json）；不引入 XSS（release notes 用纯文本渲染）。
   - `npm run build`（tsc + vite）通过。
3. **部署/发布**
   - `docker-compose.yml`：backend/frontend 增加 `image: ${IMAGE_REGISTRY:-ghcr.io}/ortony/smart-resume-{backend,frontend}:${APP_VERSION:-v1.3.4}`（保留 `build:` 供本地/首次构建）；backend 挂载 `./update-state:/app/update-state`，注入更新配置 env 透传；不设置显式 compose project name（保持现有卷命名/兼容性）。
   - `.env.example` 增加 `APP_VERSION`、`IMAGE_REGISTRY`、`UPDATE_GITHUB_REPO`、`UPDATE_GITHUB_TOKEN`（空）等，注释说明；旧 `.env` 缺省 key 仍可用（全部 `${VAR:-default}`）。
   - `update-state/.gitkeep` + `.gitignore` 忽略内容；根 `.gitignore` 已有 `.env`/`backup/`，补 `update-state/*`、`backup/` 视需要。
   - `.gitattributes`：`*.sh text eol=lf`（避免 Windows checkout CRLF 导致脚本在 Linux 失败）。
   - `.github/workflows/release-images.yml`：tag `v*` 时构建并推送 GHCR 多架构镜像（backend：amd64→Dockerfile target x86，arm64→target arm64；frontend：linux/amd64+linux/arm64）；推送版本 tag（如 `v1.4.0`）的 manifest；permissions `packages: write`；YAML 语法自检。
4. **主机侧脚本与文档**
   - `update.sh`（bash，LF）：`./update.sh [tag] [--no-pull] [--yes] [--restore-db <dump.sql.gz>]`
     - 无 tag 时从 GitHub API 取最新 release；校验 tag 格式；
     - 前置检查：部署根目录（`.env`+`docker-compose.yml`）、锁文件防并发、记录旧 `APP_VERSION`、数据卷（`smart-resume-db` 挂载的 postgres 卷名+CreatedAt）与 db 容器 ID；
     - 备份到 `backup/pre-<tag>-<ts>/`：`.env`、`docker-compose.yml`、`docker/nginx/`；`pg_dump`（容器内 `pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB"` gzip）到该目录；
     - 应用：只改 `.env` 的 `APP_VERSION` 行（缺则追加，其他行原样保留）；`--no-pull` 跳过 `docker compose pull backend frontend`；`docker compose up -d --no-build`（**绝不 `-v`**，不主动重建 database）；
     - 健康检查：backend `/actuator/health` UP、nginx `/health`、database healthy；校验 db 容器 ID 与 postgres 卷（名+CreatedAt）未变、对比旧版本；写 `update-state/status.json`（阶段：backing_up/pulling/switching/verifying/succeeded/failed/rolled_back，含 targetVersion/previousVersion/message/时间戳/requestId）；
     - 失败回滚：恢复 `.env`（备份）→ 旧版本镜像存在则 `docker compose up -d --no-build`（缺失则先 pull 旧 tag）→ 健康检查 → status `rolled_back`；日志/备份路径提示；不自动 drop/恢复 DB；`--restore-db` 作为显式受控命令（先备份当前库，停 backend，恢复 dump，启动并验健康）。
     - 成功后可清理旧备份（保留最近 N 份，如 5）。
   - `updater/updater.sh`（`--once`）：检测 `update-state/request.json`、校验版本、调用 `update.sh <version>`（可 `--no-pull` 透传）、更新 status、清理 request；`updater/install-systemd.sh` + `smart-resume-updater.service`/`.timer`（30s 轮询）模板：按当前部署目录生成 unit、写 `update-state/updater.installed`、`chmod 777 update-state`（保证容器内非 root 用户可写 request）并 enable timer；文档说明无 systemd 时可用 cron 调 `updater.sh --once`。
   - 文档：`README.md`、`README.zh-CN.md`、`docker/README.md` 增补：检查更新与更新流程、APP_VERSION/IMAGE_REGISTRY/GHCR（公开包或 `docker login ghcr.io`）、`update.sh`、`updater` 安装、备份/回滚、不要 `down -v`/不要改部署目录与项目名、更新仅替换镜像（新版若改 compose/nginx 模板需手动处理）。
5. **验证（本地 Docker，隔离环境）**
   - 在工作区外的临时目录（如 `$env:TEMP\sr-update-test`）复制部署文件 + 用测试 `.env`（非冲突端口如 nginx 18080、backend 18081、db 15432；独立目录名即独立 project/volume），构建/启动整套（`docker compose build` + `up -d`）；首次用户注册 admin，创建一条简历数据。
   - 验证 API：`/api/system/update/version`、`check`（真实 GitHub API：当前=最新 v1.3.4 应显示无更新；update available 路径由单测 mock 覆盖）、`request`（manual 模式返回命令；加 `updater.installed` 后为 updater 模式）、`status`；非 admin 403。
   - 正常更新：本地 tag 出 v1.3.5（同镜像改 tag，`--no-pull`）→ 跑 `update.sh v1.3.5 --no-pull --yes`（经由 WSL bash 或等价方式）：确认 `.env` 除 `APP_VERSION` 外逐行一致、db 容器 ID 与 postgres 卷名/CreatedAt 不变、简历数据仍在、health UP、status succeeded、备份目录含 .env/nginx/dump。
   - 失败回滚：把一个坏镜像 tag 成 v9.9.9（如 `nginx:1.31`）→ `update.sh v9.9.9 --no-pull --yes` 应检测健康失败并自动回滚到 v1.3.5，服务恢复健康、数据仍在、status rolled_back。
   - updater 流程：`updater/updater.sh --once` 处理 request 并完成更新；`--restore-db` 用演练 dump 恢复并验数据（可选但建议）。
   - 清理：测试目录 `docker compose down -v`（仅测试项目）、删除测试自建镜像（`ghcr.io/ortony/smart-resume-*` 的测试 tag）、删除临时目录；**不得删除/改动**已有的 `smart-resume-*` 容器、`smart-resume_postgres_data` 等卷、`smart-resume-backend:latest`/`smart-resume-frontend:latest` 及基础镜像（postgres:17/nginx:1.31/maven/node/alpine-java 等）；确认 `docker ps -a`/`docker volume ls` 中 owner 原有对象仍在。
   - 报告验证证据（命令/输出摘要、健康/数据/卷对比），不要泄露密码/token。

## 边界
- 不改动现有业务功能/DB schema/迁移；不改前端其他页面；不切框架。
- 不 commit 本地 `.env*`、两个 `package-lock.json`、评估/研究任务目录（`12-16-agentscope-evaluation`、`12-16-langchain4j-evaluation`、`12-16-online-update-research`）。
- 不动 owner 现有 Docker 容器/卷/镜像；验证后清理自建镜像。
- 分支 `feature/online-update`；提交并 push；是否开 PR/合并由协调方处理（可开 PR）。
