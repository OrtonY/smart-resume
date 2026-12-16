# 在线版本更新（阶段 1 + 阶段 2）实现与验证报告

日期：2026-12-16
分支：`feature/online-update`

## 1. 实现概要

- 后端新增 admin-only 在线更新模块：当前版本（build-info）、检查 GitHub Release（semver 比较、内存缓存、超时/限流友好错误）、提交更新请求（manual / updater 双模式）、读取更新状态。
- 前端系统设置弹窗为 admin 增加“版本更新”卡片：当前版本、检查更新、Release 说明纯文本展示、二次确认、manual 命令复制、updater 状态轮询与失败提示；中英文 i18n。
- 发布与部署：Compose 使用 GHCR 预构建镜像 tag（保留 `build:`），`.env.example` 新增版本/仓库/Token 配置；新增 tag 触发的多架构镜像发布 workflow、`.gitattributes`、`update-state/.gitkeep`。
- 主机侧：新增 `update.sh`（锁定/备份/仅改 `APP_VERSION`/切换/nginx 刷新/健康与数据卷校验/失败回滚/`--restore-db`）与 `updater/updater.sh` + `updater/install-systemd.sh`；README、README.zh-CN、docker/README 增补在线更新文档。

## 2. 新增 / 修改文件

### 后端
- `backend/pom.xml`：`spring-boot-maven-plugin` 增加 `build-info` 执行。
- `backend/src/main/resources/application.yml`：`app.update.*` 配置（对应 `SMART_RESUME_UPDATE_*` 环境变量）。
- `backend/src/main/resources/messages.properties`、`messages_en.properties`：在线更新错误/校验文案。
- `backend/src/main/java/com/smartresume/system/config/UpdateConfig.java`、`UpdateProperties.java`
- `backend/src/main/java/com/smartresume/system/controller/SystemUpdateController.java`
- `backend/src/main/java/com/smartresume/system/dto/SystemUpdateDtos.java`
- `backend/src/main/java/com/smartresume/system/service/SystemUpdateService.java`
- `backend/src/main/java/com/smartresume/system/service/UpdateVersionComparator.java`
- `backend/src/main/java/com/smartresume/system/service/UpdateVersionProvider.java`
- `backend/src/test/java/com/smartresume/system/service/SystemUpdateServiceTest.java`（21 个用例）
- `backend/src/test/java/com/smartresume/system/service/UpdateVersionComparatorTest.java`（5 个用例）

### 前端
- `frontend/src/features/system/components/VersionUpdateCard.tsx`（新增）
- `frontend/src/features/system/components/WorkspaceSessionCard.tsx`（admin 渲染更新卡片）
- `frontend/src/features/system/api/systemApi.ts`、`types.ts`
- `frontend/src/i18n/locales/zh-CN/system.json`、`en-US/system.json`
- `frontend/Dockerfile`：健康检查从 `wget` 改为镜像内可用的 `curl`（见演练发现）

### 部署 / 发布 / 脚本 / 文档
- `docker-compose.yml`：backend/frontend 增加 `image`；backend 挂载 `./update-state` 与更新环境变量透传；nginx 健康检查改用 `curl`（见演练发现）。
- `.env.example`、`.gitignore`、`.gitattributes`、`update-state/.gitkeep`
- `.github/workflows/release-images.yml`
- `update.sh`
- `updater/updater.sh`、`updater/install-systemd.sh`
- `README.md`、`README.zh-CN.md`、`docker/README.md`
- `.trellis/tasks/12-16-online-update/report.md`（本报告）

## 3. 后端接口与配置

| 接口 | 权限 | 说明 |
|------|------|------|
| `GET /api/system/update/version` | 登录 | `{version, buildTime, artifact}`，来自 build-info；无 build-info 时回退 `pom.properties` 或 `dev` |
| `GET /api/system/update/check?force=false` | admin | 服务端请求 `${api-base-url}/repos/${github-repo}/releases/latest`（5s 超时、可带 Bearer token）；默认 10 分钟内存缓存，`force=true` 绕过；失败返回友好 `AppException`（502/404/429 等） |
| `POST /api/system/update/request` | admin | 校验 `^v\d+\.\d+\.\d+$` 且必须等于最新 release tag；manual 返回 `{mode:"manual",version,command:"./update.sh vX.Y.Z"}` 不写文件；updater 原子写入 `update-state/request.json` 并返回 `requestId`；状态目录缺失/不可用时降级 manual |
| `GET /api/system/update/status` | admin | 读取 `update-state/status.json` + `request.json` 是否存在 + 计算 mode；无文件时 `state=idle` |

配置（`application.yml`，环境变量覆盖）：

- `app.update.github-repo: ${SMART_RESUME_UPDATE_GITHUB_REPO:OrtonY/smart-resume}`
- `app.update.github-token: ${SMART_RESUME_UPDATE_GITHUB_TOKEN:}`
- `app.update.api-base-url: ${SMART_RESUME_UPDATE_API_BASE_URL:https://api.github.com}`
- `app.update.state-dir: ${SMART_RESUME_UPDATE_STATE_DIR:./update-state}`
- `app.update.cache-minutes: ${SMART_RESUME_UPDATE_CACHE_MINUTES:10}`
- `app.update.timeout-seconds: ${SMART_RESUME_UPDATE_TIMEOUT_SECONDS:5}`
- `app.update.updater-enabled: ${SMART_RESUME_UPDATE_UPDATER_ENABLED:}`（空=按 `${state-dir}/updater.installed` 标记判定）

非 admin 调 `check/request/status` 返回 403（复用 `CurrentUserContext.requireAdmin()`）；`version` 登录即可。

## 4. 主机脚本用法

```bash
# 更新到指定版本（省略 tag 从 GitHub Releases latest 获取）
./update.sh v1.4.0
./update.sh v1.4.0 --no-pull --yes

# 显式恢复数据库（先备份当前库，停 backend，psql 恢复，重启并验健康）
./update.sh --restore-db backup/pre-v1.4.0-20261216-100000/dump.sql.gz --yes

# 主机侧 updater
sudo ./updater/install-systemd.sh --dry-run
sudo ./updater/install-systemd.sh
./updater/updater.sh --once --no-pull
```

`update.sh` 关键行为：

- 锁 `update-state/update.lock`（mkdir 原子，退出清理；冲突退出码 3），结束时清理；
- 备份 `.env`、`docker-compose.yml`、`docker/nginx/`（含 ssl，若存在）与 `pg_dump --clean --if-exists | gzip` 到 `backup/pre-<tag>-<时间>/`，备份失败中止；
- 只改 `.env` 中 `APP_VERSION=` 行（`sed` 保留其余行逐字节与结尾换行；缺失则追加）；
- `--no-pull` 时跳过 `docker compose pull backend frontend`；`App_VERSION=$tag docker compose up -d --no-build`（绝不 `-v`）；随后 `docker compose up -d --no-build --force-recreate --no-deps nginx` 刷新上游容器 IP；
- 健康校验（最长 180s，env 可覆盖 `UPDATE_HEALTH_TIMEOUT_SECONDS`）：database 健康 + backend `/actuator/health` UP + nginx `/health` + 经 nginx 代理的 `/api/system/bootstrap` 与前端 `/`；并校验 database 容器 ID、PostgreSQL 卷名与 CreatedAt 未变；读 `.env` 的 `BACKEND_PORT`/`NGINX_HTTP_PORT`，本地 curl 使用 `--noproxy '*'`；
- 成功写 `update-state/status.json`（合法 JSON，消息转义）并保留最近 5 份 `backup/pre-v*`；失败自动回滚 `.env`、旧镜像不存在时先 pull、重建旧版本与 nginx、等待健康并写 `rolled_back`（不自动动数据库）。

## 5. 静态检查 / 单测 / 构建

- 后端单测：`JAVA_HOME=JDK21 ./mvnw.cmd test` → **通过**；汇总 134 tests, failures=0, errors=0, skipped=0；其中新增 `SystemUpdateServiceTest` 21 个、`UpdateVersionComparatorTest` 5 个全部通过（覆盖 semver、mock GitHub HttpServer 成功/无更新/网络失败/限流/非法响应、缓存与 force、TTL 过期、request 校验/manual/updater/state 目录不可用/显式开关、status idle/读取/损坏文件、admin 403）。
- 后端打包：`./mvnw.cmd -DskipTests package` → **成功**；`backend-1.3.4.jar` 中存在 `META-INF/build-info.properties`（`build.version=1.3.4`、`build.artifact=backend`、`build.time=2026-12-16T04:47:13.011Z`）。
- 前端构建：`cd frontend && npm run build`（`tsc -b && vite build`）→ **成功**（40.83s）。
- 脚本语法：WSL `bash -n update.sh updater/updater.sh updater/install-systemd.sh` → OK；三个脚本均为 LF。
- YAML：Python `yaml.safe_load(.github/workflows/release-images.yml)` → OK（解析出 `name/jobs/permissions` 等；PyYAML 按 YAML 1.1 把 `on` 视作布尔键，GitHub 使用 YAML 1.2 语义，语法本身正确）。
- i18n JSON：`zh-CN/system.json`、`en-US/system.json` JSON 解析 OK。

## 6. 本地 Docker 隔离演练

### 6.1 隔离方式与发现的问题

- 临时目录：`D:\Temp\sr-update-test`（对应 WSL `/mnt/d/Temp/sr-update-test`；验证后已删除）；Compose 项目名 = 目录名 `sr-update-test`，卷为 `sr-update-test_*`，网络为 `sr-update-test_smart-resume-network`；非冲突端口 `.env`：`BACKEND_PORT=18081`、`NGINX_HTTP_PORT=18080`、`NGINX_HTTPS_PORT=18443`、`DB_PORT=15432`、`DB_NAME=smart_resume_test`。
- 因 owner 已存在同名 Exited 容器 `smart-resume-{db,backend,frontend,nginx}`，演练目录额外放置未提交的 `docker-compose.override.yml` 把 4 个容器名改为 `sr-test-*`，避免与 owner 容器冲突；仓库中的 `docker-compose.yml` 未改 container_name/ports/volumes 名称。
- 本地镜像构建：`docker compose build` 成功，生成 `ghcr.io/ortony/smart-resume-backend:v1.3.4` 与 `ghcr.io/ortony/smart-resume-frontend:v1.3.4`（后端依赖需从 Maven Central 下载，耗时约 15 分钟后编译打包成功；前端 npm ci + build 成功）。
- 演练中发现并修复的部署问题：
  1. Windows 工作区中既有 `docker/nginx/docker-entrypoint.d/10-select-templates.sh` 为 CRLF，Linux 容器执行报 `not found`；演练目录转 LF 后恢复。仓库索引本身为 LF，新增 `.gitattributes`（`*.sh text eol=lf`）保证后续检出为 LF。
  2. `nginx:1.31`（Debian 13）镜像仅含 `curl` 不含 `wget`，既有 nginx/frontend 健康检查使用 `wget` 导致 unhealthy；已将 `docker-compose.yml` 的 nginx healthcheck 与 `frontend/Dockerfile` healthcheck 改为 `curl`（镜像内可用），重建后 4 容器全部 healthy。
  3. 更新重建 backend/frontend 后容器 IP 变化，而 nginx 启动时缓存了 upstream IP，导致经 nginx 的 API/首页 502；`update.sh` 已增加在 `up -d --no-build` 与回滚后 `up -d --no-build --force-recreate --no-deps nginx` 刷新上游，并把 nginx 代理 `/api/system/bootstrap` 与前端 `/` 纳入健康校验。修复后正常更新与回滚经 nginx 的 API 均正常。
  4. 演练中 `/api/templates` 返回 500 `{"success":false,"message":"无法加载模板备份目录"}`（既有模板目录读取问题，与在线更新改动无关），因此按任务允许改用 SQL 向 `resumes` 插入测试简历（`drill-resume-1` / `Update Drill Resume`）验证数据保留；用户通过默认 admin 登录 + 注册普通用户 `member` 创建。
  5. 演练中途 Docker Desktop 引擎意外停止一次，重新启动后 owner 容器仍保持 Exited、未做任何修改；演练继续完成。

为隔离演练使用的测试 `.env` 与账号密码未写入本报告；验证后临时目录、测试容器/卷/网络/镜像均已清理。

### 6.2 API 验证（真实 GitHub Release：latest = v1.3.4）

Python 脚本对 `http://127.0.0.1:18080/api` 共 15 项断言全部 PASS：

- admin `GET /system/update/version` → 200：`version=v1.3.4`、`buildTime=2026-12-16T05:06:22Z`、`artifact=backend`（build-info 生效）。
- admin `GET /system/update/check?force=false` → 200：`currentVersion=v1.3.4`、`latestVersion=v1.3.4`、`updateAvailable=false`、`cached=false`、`mode=manual`；第二次调用 `cached=true` 且 `checkedAt` 不变。
- 普通用户（member）：`version` 200 可读；`check` / `request` / `status` 均 403 `message=需要管理员权限`。
- `GET /system/update/status`（无状态文件）→ `mode=manual, pending=false, state=idle`。
- manual 模式 `POST /system/update/request {"version":"v1.3.4"}` → 200 `{mode:"manual", version:"v1.3.4", command:"./update.sh v1.3.4", requestId:null}`，且未写 `request.json`。
- request 校验：非法格式 `1.3.4` → 400 “版本号格式无效，必须形如 v1.2.3”；非最新 `v9.9.9` → 400 “只能更新到最新发布版本：v1.3.4”。
- 创建 `update-state/updater.installed` 后：check `mode=updater`；`POST /request {"version":"v1.3.4"}` → `mode=updater` 且写入 `request.json`（`version=v1.3.4`、`requestedBy=admin`、`requestedAt`、`requestId` 与响应一致）；`GET /status` → `mode=updater, pending=true, requestId` 匹配。

### 6.3 正常更新（v1.3.4 → v1.3.5）

基线（更新前）：
- 测试 database 容器 ID：`ad775b753bc346953936f8656e05d21bf726579cb82212940a468e693f4ec8ea`
- PostgreSQL 卷：`sr-update-test_postgres_data`，CreatedAt：`2026-12-16T05:07:04Z`
- 4 容器 healthy；简历数据 `resumes(deleted=false)` = 1（title `Update Drill Resume`），users = 2

操作（WSL + docker.exe wrapper，仓库脚本 LF）：
```bash
docker tag ghcr.io/ortony/smart-resume-backend:v1.3.4 ghcr.io/ortony/smart-resume-backend:v1.3.5
docker tag ghcr.io/ortony/smart-resume-frontend:v1.3.4 ghcr.io/ortony/smart-resume-frontend:v1.3.5
./update.sh v1.3.5 --no-pull --yes
```

结果（exit 0）：
- 日志：`05:22:19` 开始 v1.3.4→v1.3.5；备份 `backup/pre-v1.3.5-20261216-052220`；`05:22:31` 重建 nginx；`05:22:39` 健康检查通过；数据存储校验通过；更新完成。
- `.env` 与备份 `diff -u` 仅显示 `APP_VERSION=v1.3.4` → `APP_VERSION=v1.3.5` 一行；排除 `APP_VERSION` 后两者完全一致；`.env` 行数前后均为 17。
- 备份目录包含 `.env`、`docker-compose.yml`、`docker/nginx/**`（与 `docker/nginx` 递归 diff 一致）、`dump.sql.gz`（`gzip -t` 通过）。
- 存储校验：db 容器 ID、卷名、CreatedAt 与基线完全一致（`DB_ID_UNCHANGED=True`、`VOLUME_UNCHANGED=True`、`VOLUME_CREATED_UNCHANGED=True`）。
- 运行镜像：backend `ghcr.io/ortony/smart-resume-backend:v1.3.5`、frontend `ghcr.io/ortony/smart-resume-frontend:v1.3.5`。
- 数据保留：DB 简历数 = 1；经 nginx 的 `GET /api/resumes` → `success=true, total=1, titles=['Update Drill Resume']`；`/health`=`healthy`、backend `/actuator/health`=`UP`。
- `update-state/status.json` 合法 JSON：`state=succeeded, targetVersion=v1.3.5, previousVersion=v1.3.4, startedAt=2026-12-16T05:22:19Z, finishedAt=2026-12-16T05:22:39Z, requestId=""`；锁目录已清理；4 容器最终均 healthy。

### 6.4 失败回滚（坏镜像 v9.9.9）

- 首次模拟仅把 backend 打 v9.9.9 tag 而缺少 frontend v9.9.9 本地镜像：`up -d --no-build` 尝试拉取缺失 frontend 镜像失败 → 自动回滚到 v1.3.5，`status=rolled_back`、exit 1，验证了切换前失败路径。（出现一次对 ghcr 的 frontend:v9.9.9 拉取尝试被拒绝；随后回滚成功。）
- 正式健康失败演练：`docker tag nginx:1.31 ghcr.io/ortony/smart-resume-backend:v9.9.9`，并 `docker tag` 正常 v1.3.5 frontend 为 v9.9.9，执行：
```bash
./update.sh v9.9.9 --no-pull --yes
```
- 日志：`05:24:16` 开始 v1.3.5→v9.9.9；备份 `backup/pre-v9.9.9-20261216-052417`；`05:24:34` 开始验证；`05:26:28` 检测到 `backend 容器健康检查失败（unhealthy）` 并开始回滚；`05:26:45` 回滚后健康检查通过；`05:26:46` 数据存储校验通过、回滚成功；进程 exit 1。
- 回滚后状态：`status.json` 合法 JSON，`state=rolled_back, targetVersion=v9.9.9, previousVersion=v1.3.5`，message 含失败原因与备份目录 `backup/pre-v9.9.9-20261216-052417`；`.env` 恢复为 `APP_VERSION=v1.3.5`；运行镜像回到 backend/frontend `v1.3.5`；db 容器 ID/卷/ CreatedAt 与基线一致；简历数 = 1，经 nginx 的 `/api/resumes` 返回 `total=1, titles=['Update Drill Resume']`；4 容器 healthy；锁已清理；备份目录含 `.env`/`docker-compose.yml`/`dump.sql.gz`（gzip 有效）。

### 6.5 updater 流程

- 当前版本 v1.3.5，`update-state/updater.installed` 存在；通过 API `POST /api/system/update/request {"version":"v1.3.4"}`（GitHub latest = v1.3.4）→ 200 `mode=updater`，写入 `update-state/request.json`（requestId `0fb938e0-0833-412c-b2c0-a1bbfc52e105`、version v1.3.4、requestedBy admin）；`GET /status` 显示 `mode=updater, pending=true`。
- 执行 `./updater/updater.sh --once --no-pull` → exit 0；日志显示处理请求、调用 `update.sh` 完成 v1.3.5→v1.3.4（含备份、nginx 刷新、健康/存储校验）、`update.sh 退出码: 0`、清理 `update-state/request.json`。
- 验证：`status.json` `state=succeeded, targetVersion=v1.3.4, previousVersion=v1.3.5, requestId` 与请求一致；`request.json` 已清理；`backup/updater.log` 存在（3 行）；备份 `backup/pre-v1.3.4-20261216-052756` 完整且 gzip 有效；`backup/pre-v*` 超过 5 份时自动清理旧备份（清理了 2 份旧的，保留最近 5 份）；`.env` `APP_VERSION=v1.3.4`；数据保留（简历 1 条、API via nginx 正常）；4 容器 healthy；db 容器 ID/卷/CreatedAt 基线一致。
- 另验证不带 tag：`./update.sh --no-pull --yes` 从 GitHub Releases latest 读取到 `v1.3.4` 并完成同版本更新与备份清理，exit 0。

### 6.6 `--restore-db` 演练

- 先 `DELETE FROM resumes WHERE id='drill-resume-1'` 模拟数据丢失，`resumes(deleted=false)` 计数变为 0。
- 未带 `--yes` 非交互执行 `./update.sh --restore-db backup/pre-v1.3.5-20261216-052220/dump.sql.gz` → exit 1，提示“非交互模式执行 --restore-db 需要 --yes 确认”，未改动数据。
- 执行 `./update.sh --restore-db backup/pre-v1.3.5-20261216-052220/dump.sql.gz --yes` → exit 0：
  - 先备份当前库到 `backup/pre-restore-20261216-052930.sql.gz`（gzip 有效）；
  - 停止 backend → `gunzip -c dump | psql -v ON_ERROR_STOP=1` 恢复（约 11s）→ 重新启动 backend；
  - 健康检查 05:29:54 通过、数据存储校验通过（db 容器 ID/卷/CreatedAt 未变），`status.json` `state=succeeded`，message 记录恢复来源与恢复前备份路径；
  - 数据恢复：DB 简历数从 0 回到 1（title `Update Drill Resume`），users = 2；经 nginx `/api/resumes` 返回 `total=1`；4 容器 healthy。

### 6.7 清理确认

- 在临时目录执行 `docker compose down -v`（仅 `sr-update-test` 项目）：4 个 `sr-test-*` 容器、4 个 `sr-update-test_*` 卷、`sr-update-test_smart-resume-network` 已删除。
- 删除自建镜像：`ghcr.io/ortony/smart-resume-backend:v1.3.4/v1.3.5/v9.9.9`、`ghcr.io/ortony/smart-resume-frontend:v1.3.4/v1.3.5/v9.9.9`，以及本次重建 frontend 产生的悬空镜像 `05e69bf21b47`；`docker images` 中已无 `ghcr.io/ortony/*`，无悬空镜像。
- 删除临时目录 `D:\Temp\sr-update-test` 与本次创建的 `D:\Temp\sr-*` 辅助脚本/token 文件。
- 清理后核对 owner 原有 Docker 对象：
  - 容器：`smart-resume-backend`（Exited 143）、`smart-resume-db`/`smart-resume-frontend`/`smart-resume-nginx`（Exited 0）均仍在，状态与开始时一致；`smart-resume-db` 容器 ID 仍为 `b0c62bbd0975f494bee6e046d5713ffe50b644e4b3580762f6411f0b111aeb54`（与开始时一致）；`autodev-pg`/`autodev-redis` 未动；无 `sr-test-*` 残留。
  - 卷：`smart-resume_postgres_data`（CreatedAt `2026-06-16T10:41:01Z`，未变）、`smart-resume_backend_logs`、`smart-resume_maven_cache`、`smart-resume_nginx_logs` 均仍在；无 `sr-update-test_*` 残留。
  - 镜像：`smart-resume-backend:latest`、`smart-resume-frontend:latest`、`postgres:17`、`nginx:1.31`、`maven:3.9-amazoncorretto-21-alpine`、`node:20-alpine`、`alpine/java:21-jre` 等原有镜像均仍在；没有 `ghcr.io/ortony/*` 测试 tag。
  - 网络：`smart-resume_smart-resume-network` 仍在；无 `sr-update-test_*` 网络。
- 说明：Docker BuildKit 构建缓存为 Docker Desktop 全局共享缓存，未执行 prune 以免影响 owner 既有缓存；未删除任何 owner 镜像/容器/卷。
- 清理备注：清理 `D:\Temp` 下本次创建的 `sr-*` 辅助文件时，一并删除了同目录下既有的 `sr-backend-upgrade.log`、`sr-backend-upgrade2.log` 及对应空 `.err.log` 临时日志（非仓库文件、非 Docker 对象）。

## 7. 已知限制 / 未覆盖

- 本地仅验证 x86_64 镜像；arm64 镜像构建与多架构 manifest 由 GitHub Actions 执行，未本地实测。
- `.github/workflows/release-images.yml` 未在本地运行（仅做 YAML 语法校验）；GHCR 推送需在仓库 Actions 中验证。
- 演练更新使用 `--no-pull` 与本地 `docker tag` 镜像，真实 `docker compose pull` 从 GHCR 拉取路径未在本地执行；版本检查/请求校验已使用真实 GitHub API（latest = v1.3.4）。
- 未模拟新版本包含新 Flyway 迁移的升级；回滚仅切回旧镜像，不自动恢复数据库（`--restore-db` 为显式命令）。
- 前端界面已通过 `tsc + vite build` 与 API 联调验证，未在浏览器中人工点击 UI 流程。
- 演练发现既有 `/api/templates` 返回 500（无法加载模板备份目录），未在本次任务范围内修改；测试简历通过 SQL 插入。
- 本地演练时 `nginx:1.31` 缺少 `wget` 与 nginx upstream IP 缓存问题已按 6.1 修复（compose/frontend Dockerfile healthcheck 改 curl、update.sh 增加 nginx 刷新与代理健康校验）。
