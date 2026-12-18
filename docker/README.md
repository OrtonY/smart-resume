# Smart Resume Docker 部署指南

本项目使用 Docker Compose 实现一键部署，包含以下服务：
- **PostgreSQL 17.6** - 数据库
- **MinerU 3.4.5（默认 CPU sidecar）** - PDF 文档解析（可选外部服务或 GPU）
- **Spring Boot 3 + JDK 21** - 后端服务
- **React + Node 20** - 前端应用
- **Nginx** - 反向代理（解决跨域，统一访问入口）

## 部署架构

```
用户请求 → Nginx (80/443)
           ├─ / → Frontend (React 静态文件)
           └─ /api → Backend (Spring Boot)
                      └─ Database (PostgreSQL)
                      └─ MinerU (PDF → Markdown, 可选)
```

**数据库初始化流程：**
1. PostgreSQL 容器首次启动时自动创建 `POSTGRES_DB` 指定的数据库（默认 `smart_resume`）
2. 执行 `docker/init-db/` 目录下的 SQL 脚本（设置时区、创建扩展等）
3. Spring Boot 启动后，Flyway 自动执行数据库迁移（创建表结构）

## 快速开始

### 1. 环境准备

确保已安装：
- Docker >= 20.10
- Docker Compose >= 2.30 (optional `required: false` dependencies and `gpus` override)

### 2. 配置环境变量

```bash
# 复制环境变量配置文件
cp .env.example .env

# 编辑配置文件，修改必要的配置项
vim .env
```

**重要配置项说明：**

| 配置项 | 说明 | 默认值 | 是否必须修改 |
|--------|------|--------|--------------|
| `DB_PASSWORD` | 数据库密码 | `postgres` | ✅ 生产环境必须修改 |
| `TOKEN_SECRET` | JWT 密钥 | `change-me-in-production-use-a-long-random-string` | ✅ 生产环境必须修改 |
| `APP_DOMAIN` | 应用访问域名，用于 Nginx `server_name` | `localhost` | ✅ 域名部署时修改 |
| `NGINX_HTTP_PORT` | HTTP 端口 | `80` | ⚠️ 端口冲突时修改 |
| `BACKEND_PORT` | 后端服务端口 | `8080` | ⚠️ 端口冲突时修改 |
| `DB_PORT` | 数据库端口 | `5432` | ⚠️ 端口冲突时修改 |
| `DOCKER_IMAGE_ARCH` | 后端基础镜像架构（`x86` / `arm64`） | `x86` | ⚠️ ARM64 主机设置为 `arm64` |

### 3. 启动服务

```bash
# 构建并启动所有服务
docker-compose up -d

# 查看服务状态
docker-compose ps

# 查看服务日志
docker-compose logs -f
```

### 4. 访问应用

- **前端应用**: http://localhost
- **后端 API**: http://localhost/api
- **数据库**: localhost:5432

### 5. 验证部署（可选）

运行验证脚本检查数据库初始化状态：

```bash
./verify-db.sh
```

## 常见问题

部署过程中遇到问题？查看 [FAQ 文档](FAQ.md) 获取详细的故障排查指南。

常见问题包括：
- 数据库初始化和连接问题
- 端口冲突解决方案
- 后端启动失败排查
- Nginx 配置和 HTTPS 设置
- 性能优化建议

## 常用命令

### 服务管理

```bash
# 启动服务
docker-compose up -d

# 停止服务
docker-compose stop

# 重启服务
docker-compose restart

# 停止并删除服务（保留数据卷）
docker-compose down

# 停止并删除服务及数据卷（⚠️ 会删除数据库数据）
docker-compose down -v

# 重新构建镜像
docker-compose build

# 重新构建并启动
docker-compose up -d --build
```

### 日志查看

```bash
# 查看所有服务日志
docker-compose logs -f

# 查看特定服务日志
docker-compose logs -f backend
docker-compose logs -f frontend
docker-compose logs -f database
docker-compose logs -f nginx

# 查看最近 100 行日志
docker-compose logs --tail=100 backend
```

### 进入容器

```bash
# 进入后端容器
docker-compose exec backend sh

# 进入数据库容器
docker-compose exec database psql -U postgres -d smart_resume

# 进入 Nginx 容器
docker-compose exec nginx sh
```

### 数据库操作

```bash
# 连接数据库
docker-compose exec database psql -U postgres -d smart_resume

# 备份数据库
docker-compose exec database pg_dump -U postgres smart_resume > backup.sql

# 恢复数据库
cat backup.sql | docker-compose exec -T database psql -U postgres -d smart_resume
```

## 目录结构

```
.
├── docker-compose.yml          # Docker Compose 主配置文件
├── .env.example                # 环境变量配置示例
├── .env                        # 环境变量配置（需自行创建）
├── backend/
│   └── Dockerfile              # 后端服务 Dockerfile
├── frontend/
│   └── Dockerfile              # 前端服务 Dockerfile
└── docker/
    ├── nginx/
    │   ├── nginx.conf          # Nginx 主配置
    │   ├── docker-entrypoint.d/
    │   │   └── 10-select-templates.sh # 按 ENABLE_HTTPS 选择模板
    │   ├── optional-templates/
    │   │   └── https.conf.template # HTTPS 配置模板
    │   ├── snippets/
    │   │   └── proxy-locations.conf # HTTP/HTTPS 共用代理规则
    │   ├── templates/
    │   │   ├── 00-upstreams.conf.template # 上游服务配置
    │   │   └── default.conf.template # HTTP 站点配置模板
    │   └── ssl/                # SSL 证书目录（可选）
    └── init-db/
        └── 01-init.sql         # 数据库初始化脚本
```

## 高级配置

### 启用 HTTPS

1. 准备 SSL 证书，将证书文件放到 `docker/nginx/ssl/` 目录：
   ```
   docker/nginx/ssl/cert.pem
   docker/nginx/ssl/key.pem
   ```

2. 修改 `.env` 文件：
   ```env
   ENABLE_HTTPS=true
   NGINX_HTTPS_PORT=443
   ```

3. 重新创建 Nginx 容器，使启动脚本自动生成 HTTPS 配置：
   ```bash
   docker-compose up -d --force-recreate nginx
   ```

启用 HTTPS 时，Nginx 启动脚本会检查证书文件是否存在；缺少 `cert.pem` 或 `key.pem` 时容器会停止并输出错误。

### ARM64 支持

后端 `backend/Dockerfile` 提供 `x86` 与 `arm64` 两个构建 target，通过 `.env` 中的 `DOCKER_IMAGE_ARCH` 选择：

| `DOCKER_IMAGE_ARCH` | 构建镜像（builder） | 运行镜像（runtime） | 适用主机 |
|---------------------|---------------------|---------------------|----------|
| `x86`（默认） | `maven:3.9-amazoncorretto-21-alpine` | `alpine/java:21-jre` | x86_64 |
| `arm64` | `maven:3.9-eclipse-temurin-21-alpine` | `eclipse-temurin:21-jre-alpine` | Apple Silicon / ARM 服务器 |

- 默认值 `x86` 保持原有 x86_64 镜像与行为，x86_64 主机无需修改。
- ARM64 主机在 `.env` 中设置 `DOCKER_IMAGE_ARCH=arm64`，然后执行 `docker-compose up -d --build` 即可。
- PostgreSQL、Nginx、Node 等镜像本身已支持多架构，无需切换；该配置项只影响后端镜像。
- 直接执行 `docker build`（不带 `--target`）时默认产出 `x86` target。

### 自定义 JVM 参数

编辑 `.env` 文件：
```env
JAVA_OPTS=-Xms1g -Xmx2g -XX:+UseG1GC -XX:MaxGCPauseMillis=200
```

### 修改 Nginx 配置

1. 编辑 `docker/nginx/templates/default.conf.template`、`docker/nginx/optional-templates/https.conf.template` 或 `docker/nginx/snippets/proxy-locations.conf`
2. 重新创建 Nginx 容器以重新渲染模板：
   ```bash
   docker-compose up -d --force-recreate nginx
   ```

修改 `.env` 中的 `APP_DOMAIN` 或 `ENABLE_HTTPS` 后同样需要重新创建 Nginx 容器，生成后的 `server_name` 和 HTTPS server 会使用新的配置。

### 数据持久化

数据通过 Docker 卷进行持久化：
- `postgres_data` - 数据库数据
- `knowledge_data` - 知识库工作区（上传文档、解压后的代码仓库；默认挂载 `/app/data/knowledge`）
- `mineru_models` - MinerU 模型缓存（首次解析 PDF 时下载，后续复用）
- `backend_logs` - 后端日志
- `maven_cache` - Maven 依赖缓存
- `nginx_logs` - Nginx 日志

查看卷信息：
```bash
docker volume ls
docker volume inspect smart-resume_postgres_data
```

### RAG 知识库：内置 / 外部 MinerU 与外部 PostgreSQL

默认的 `docker compose up -d` 会启动内置基础设施，不需要外部服务：

- `database`：`pgvector/pgvector:pg17`。Flyway V31 自动启用 `vector` 与 `pg_trgm`；后端在迁移前会做扩展/权限预检，缺少扩展或当前用户无权创建时直接给出明确错误。
- `mineru`：内置 MinerU 3.4.5 CPU sidecar（`docker/mineru/Dockerfile`），只在 Compose 内网提供 `http://mineru:8000`，不发布到宿主机端口。后端默认 `SMART_RESUME_MINERU_BASE_URL=http://mineru:8000` 且请求携带 `backend=pipeline`。首次构建会安装 MinerU/PyTorch（镜像较大），首次解析 PDF 会下载模型（缓存在 `mineru_models` 卷）；MinerU 超时或失败时自动回退 PDFBox，文档标记为 `PARTIAL` 并展示原因。
- 内置 MinerU 默认限制：1 并发、处理窗口 16、内存 `6g`；可用 `.env` 的 `MINERU_MEMORY_LIMIT`、`MINERU_API_MAX_CONCURRENT_REQUESTS`、`MINERU_PROCESSING_WINDOW_SIZE`、`MINERU_MODEL_SOURCE`、`MINERU_VERSION` 调整。

**MinerU GPU 模式（可选）**

需要 NVIDIA GPU 与可用的 Docker GPU 运行时。只需在根目录 `.env` 中把设备模式改为 `cuda`，然后正常执行 `docker compose up -d`：

```env
MINERU_DEVICE_MODE=cuda
```

Compose 的 `COMPOSE_PROFILES` 行会根据该值启用内置 `mineru-gpu` 服务（`gpus: all`、`MINERU_DEVICE_MODE=cuda`）并跳过 CPU 服务；切回 CPU 只需改回 `MINERU_DEVICE_MODE=cpu`。不需要额外的 compose 文件或命令行参数。

**外部 MinerU（可选）**

外部服务需兼容 MinerU 3.x 的 `POST /file_parse`（`multipart` 字段 `files`，返回 JSON `results.<file>.md_content`）：

```env
SMART_RESUME_MINERU_BASE_URL=http://192.168.1.20:8000
```

在根目录 `.env` 写入这一项后直接执行 `docker compose up -d`：Compose 会自动停用内置 `mineru` 服务（不构建、不启动），后端使用该地址调用外部服务。未填写时后端默认使用内置 `http://mineru:8000`。不需要额外的 override 文件或 `COMPOSE_FILE`。

**外部 PostgreSQL（可选，需要 vector + pg_trgm）**

```env
SMART_RESUME_DB_URL=jdbc:postgresql://192.168.1.10:5432/smart_resume
SMART_RESUME_DB_USERNAME=postgres
SMART_RESUME_DB_PASSWORD=change-me
```

在根目录 `.env` 填写 `SMART_RESUME_DB_URL`（以及可选的 `SMART_RESUME_DB_USERNAME` / `SMART_RESUME_DB_PASSWORD`）后，`docker compose up -d` 会自动停用内置 `database` 服务并把这三项传给后端；不填写时自动使用内置数据库（连接串仍由 `DB_NAME` / `DB_USER` / `DB_PASSWORD` 构造）。外部数据库需已提供 `pgvector` 与 `pg_trgm`，或后端数据库用户具备创建扩展所需权限（超级用户/管理员预装均可）。`update.sh` 会检查实际生效的 Compose 服务并识别外部数据库模式：跳过 database 容器 ID / 数据卷校验，备份与 `--restore-db` 改为通过连接串使用 `pgvector/pgvector:pg17` 镜像里的 `pg_dump` / `psql`（可用 `SMART_RESUME_PG_TOOL_IMAGE` 指定等价工具镜像）；无需本地安装 PostgreSQL 客户端。

同时使用外部数据库与外部 MinerU：

```env
SMART_RESUME_DB_URL=jdbc:postgresql://192.168.1.10:5432/smart_resume
SMART_RESUME_DB_USERNAME=postgres
SMART_RESUME_DB_PASSWORD=change-me
SMART_RESUME_MINERU_BASE_URL=http://192.168.1.20:8000
```

两者都填写时，`docker compose up -d` 只会启动 backend / frontend / nginx，不再构建或启动内置 database 与 mineru。只配置其中一个时，另一个仍使用内置服务。GPU/CPU 同样只由 `.env` 控制：`MINERU_DEVICE_MODE=cuda` 会自动启用 `mineru-gpu` profile 并跳过 CPU 服务，`cpu` 则相反。

> **`.env` 中需要保留 `COMPOSE_PROFILES` 这一行**（`.env.example` 已包含）：
> `COMPOSE_PROFILES=${SMART_RESUME_DB_URL:+disabled-db}${SMART_RESUME_DB_URL:-db-internal},${SMART_RESUME_MINERU_BASE_URL:+disabled-mineru}${SMART_RESUME_MINERU_BASE_URL:-${MINERU_DEVICE_MODE:-cpu}}`
> 它根据外部 URL 与 `MINERU_DEVICE_MODE` 计算生效的内置服务 profile，因此无需 override 文件。从旧版本升级时，把 `MINERU_DEVICE_MODE` 与 `COMPOSE_PROFILES` 两行补到现有 `.env` 即可；其余环境变量见项目根目录 `.env.example`。

## 在线更新

### 发布流程（维护者）

1. 在专用分支修改版本号：`backend/pom.xml`、`frontend/package.json`、`browser-extension/package.json`（同步更新 lockfile 与默认 `APP_VERSION` 示例），合并到 `develop` 后，再通过 `develop` → `master` 的发布 PR 合并到 `master`。
2. 在发布提交上打标签并推送：`git tag v1.4.0 && git push origin v1.4.0`。
3. GitHub Actions（`.github/workflows/release-images.yml`）会在 tag 推送时构建并推送镜像到 GHCR：
   - `ghcr.io/ortony/smart-resume-backend:v1.4.0`（多架构 manifest，包含 `-amd64` / `-arm64`）
   - `ghcr.io/ortony/smart-resume-frontend:v1.4.0`（linux/amd64 + linux/arm64）
   全部镜像与 manifest 成功后，工作流会自动创建 GitHub Release 并生成发布说明，无需手动创建 Release。
4. GHCR 包设为 **public**（推荐），或在服务器上执行 `docker login ghcr.io -u <github-user>`（PAT 需 `read:packages` 权限）；GitHub Actions 使用内置 `GITHUB_TOKEN`（需要 `packages: write`）。

`.env` 中与更新/镜像相关的配置：

| 配置项 | 说明 | 默认值 |
|--------|------|--------|
| `APP_VERSION` | 当前运行版本，也是 Compose 使用的镜像 tag | `v1.3.7` |
| `IMAGE_REGISTRY` | 镜像仓库地址 | `ghcr.io` |
| `UPDATE_GITHUB_REPO` | 检查更新使用的 GitHub 仓库 | `OrtonY/smart-resume` |
| `UPDATE_GITHUB_WEB_BASE_URL` | 检查更新访问的 GitHub 网页地址 | `https://github.com` |

Compose 始终使用 `${VAR:-默认值}`，旧 `.env` 缺少这些键也能正常启动。

### 检查更新与系统设置

管理员登录后打开“系统设置”，可见“版本更新”卡片：
- 显示当前版本，点击“检查更新”由后端请求 `https://github.com/<repo>/releases/latest` 并解析重定向 `Location` 得到最新版本（可用 `SMART_RESUME_UPDATE_WEB_BASE_URL` 覆盖，默认 `https://github.com`）；无需 Token；
- 遇 GitHub 限流（429/403）时按 `Retry-After` / `x-ratelimit-reset` 记录恢复时间，期间不重复请求，直接返回已有缓存或提示稍后重试；
- 检查结果以按钮右侧小图标展示（已是最新/发现新版本/检查失败），更新进度以当前版本右侧小图标展示；鼠标悬浮或键盘聚焦图标时弹框展示详情，发现新版本时弹框底部包含“更新”按钮，不再用内联 Alert 挤压下方表单；
- 默认 Docker Compose 部署自带 `smart-resume-updater` sidecar：自动写入 `update-state/updater.installed`，点击“更新”并二次确认后界面写入 `update-state/request.json`，sidecar 启动独立作业容器执行 `updater/updater.sh --once`（复用 `update.sh` 的备份/拉取/切换/健康检查/回滚流程），界面轮询 `update-state/status.json` 显示进度与结果，无需手动脚本；
- `manual` 兜底模式（设置 `SMART_RESUME_UPDATE_UPDATER_ENABLED=false` 或未启动 sidecar 且无 systemd updater 标记时）：展示可复制的 `./update.sh vX.Y.Z` 命令；
- 从旧版本升级时，请同步最新 `docker-compose.yml` 与 `updater/`（含 `Dockerfile`、`sidecar-updater.sh`），再执行 `docker compose up -d`。

后端相关接口（均需要登录，`check/request/status` 仅 admin）：`GET /api/system/update/version`、`GET /api/system/update/check?force=false`、`POST /api/system/update/request`、`GET /api/system/update/status`。

### 主机侧更新脚本

```bash
cd /path/to/smart-resume

# 更新到指定版本（省略 tag 时请求 GitHub releases/latest 并解析重定向获取最新版本）
./update.sh v1.4.0

# 使用本地已有镜像，不访问镜像仓库
./update.sh v1.4.0 --no-pull

# 非交互（供 cron/updater 使用）
./update.sh v1.4.0 --yes
```

执行流程：加锁 `update-state/update.lock` → 备份 `.env`、`docker-compose.yml`、`docker/nginx/` 与 `pg_dump --clean --if-exists` 到 `backup/pre-<tag>-<时间>/` → 只改 `.env` 的 `APP_VERSION=` 行 → `docker compose pull backend frontend` → `docker compose up -d --no-build`（绝不 `down -v`）→ 重建 nginx 刷新上游容器 IP → 校验 database/backend/nginx 健康以及 nginx 代理 `/api/system/bootstrap` 与前端 `/` 正常 → 校验 database 容器 ID 与 PostgreSQL 数据卷名/CreatedAt 未变 → 写入 `update-state/status.json`。成功后保留最近 5 份备份。

失败时自动回滚：恢复 `.env` 备份、必要时拉取旧版本镜像、`docker compose up -d --no-build` 启动旧版本并重建 nginx、等待健康，状态写为 `rolled_back`（不自动改动数据库）。

### 主机侧 updater（Docker Compose sidecar / 兜底 systemd timer 与 cron）

默认 `docker compose up -d` 会启动 `updater` 服务（`smart-resume-updater`，镜像 `${IMAGE_REGISTRY:-ghcr.io}/ortony/smart-resume-updater:latest`）：

- 挂载 `/var/run/docker.sock` 与 `./:/deploy`，启动时创建 `update-state/`、设置 `chmod 777` 并写入 `update-state/updater.installed`，使后端自动进入 `updater` 模式；
- 每 2 秒轮询 `update-state/request.json`，检测到请求且无 `update.lock` 时启动独立一次性作业容器（同镜像、同 Docker socket、部署目录按**相同宿主机绝对路径**挂载、传入 `COMPOSE_PROJECT_NAME`），执行宿主 `updater/updater.sh --once`；
- 作业容器独立于 sidecar，更新期间若 Compose 重建 sidecar 也不会中断更新；`update.sh` 的备份、拉取、切换、健康检查、失败回滚规则保持不变；
- `updater` 镜像使用固定 `latest` 标签，发布工作流会构建 `linux/amd64` 与 `linux/arm64` 镜像并推送到 GHCR；更新过程只拉取 backend/frontend，不会重建 updater 自身。更新镜像工具链可执行 `docker compose pull updater && docker compose up -d updater`。

不使用 Compose sidecar 时（例如直接运行后端源码，或希望关闭 Docker socket 权限），可使用 systemd timer 兜底：

```bash
# 预览生成的 systemd unit（不做修改）
sudo ./updater/install-systemd.sh --dry-run

# 安装并启动 30 秒轮询 timer
sudo ./updater/install-systemd.sh
```

安装脚本会生成 `/etc/systemd/system/smart-resume-updater.service`（`ExecStart=<部署目录>/updater/updater.sh --once`）与 `smart-resume-updater.timer`（`OnUnitActiveSec=30s`），创建 `update-state/updater.installed`，并把 `update-state` 设为 `chmod 777` 以便后端容器写入请求。

无 systemd 的环境使用 cron：

```cron
* * * * * cd /path/to/smart-resume && ./updater/updater.sh --once >> backup/updater.log 2>&1
```

updater 读取 `update-state/request.json`，校验版本格式后调用 `./update.sh <version> --yes`，记录日志到 `backup/updater.log`，处理结束后清理请求文件。

### 数据库备份恢复

```bash
# 交互确认
./update.sh --restore-db backup/pre-v1.4.0-20261216-100000/dump.sql.gz

# 非交互确认
./update.sh --restore-db backup/pre-v1.4.0-20261216-100000/dump.sql.gz --yes
```

恢复流程：先把当前数据库备份到 `backup/pre-restore-<时间>.sql.gz` → 停止 backend → `gunzip -c <dump> | psql -v ON_ERROR_STOP=1` 恢复 → 重新启动 backend 并等待健康。该操作会覆盖现有数据库内容，仅在确认需要时使用。

### 硬规则

- 绝不执行 `docker compose down -v`，绝不删除/重建 `postgres_data` 卷。
- 不要移动/重命名部署目录，不要修改 Compose 项目名（默认项目名=目录名，会决定卷名前缀）。
- 更新只修改 `.env` 的 `APP_VERSION` 一行，不改动其他配置、SSL 证书、`docker-compose.override.yml` 与本地 env 文件。
- 更新只替换镜像；新版本若修改了 `docker-compose.yml` 或 Nginx 模板，需要手动同步。
- 本地验证在隔离临时目录与非冲突端口中完成，验证后清理自建容器/卷/镜像；演练记录见 `.trellis/tasks/12-16-online-update/report.md`。

## 生产环境部署建议

### 安全配置

1. **修改默认密码**：
   - 数据库密码 `DB_PASSWORD`
   - JWT 密钥 `TOKEN_SECRET`（建议使用 32 位以上随机字符串）

2. **使用 HTTPS**：
   - 配置有效的 SSL 证书
   - 强制 HTTP 重定向到 HTTPS

3. **限制端口暴露**：
   - 仅暴露 Nginx 的 80/443 端口
   - 注释掉 `docker-compose.yml` 中后端和数据库的 `ports` 配置

### 性能优化

1. **调整 JVM 参数**：
   ```env
   JAVA_OPTS=-Xms2g -Xmx4g -XX:+UseG1GC -XX:MaxGCPauseMillis=200
   ```

2. **数据库连接池**：
   在 `backend/src/main/resources/application-prod.yml` 中配置

3. **Nginx 缓存**：
   根据实际情况调整静态资源缓存策略

### 监控与日志

1. **日志收集**：
   ```bash
   # 定期查看日志
   docker-compose logs --tail=1000 backend > backend.log
   ```

2. **健康检查**：
   ```bash
   # 检查所有服务健康状态
   docker-compose ps
   ```

3. **资源监控**：
   ```bash
   # 查看容器资源使用情况
   docker stats
   ```

## 故障排查

### 服务无法启动

```bash
# 查看详细日志
docker-compose logs backend

# 检查容器状态
docker-compose ps

# 检查端口占用
netstat -tulpn | grep 80
```

### 数据库连接失败

```bash
# 检查数据库是否启动
docker-compose ps database

# 检查数据库日志
docker-compose logs database

# 手动测试连接
docker-compose exec backend nc -zv database 5432
```

### 前端无法访问后端 API

1. 检查 Nginx 配置是否正确
2. 检查后端服务是否启动
3. 查看 Nginx 错误日志：
   ```bash
   docker-compose logs nginx
   ```

### 清理并重建

```bash
# 停止所有服务
docker-compose down

# 删除所有镜像
docker-compose down --rmi all

# 删除数据卷（⚠️ 会删除数据）
docker-compose down -v

# 重新构建并启动
docker-compose up -d --build
```

## 开发环境

如果只想在开发环境使用 Docker 数据库：

```bash
# 只启动数据库服务
docker-compose up -d database

# 本地启动后端和前端
cd backend && ./mvnw spring-boot:run
cd frontend && npm run dev
```

## 更多信息

- 项目文档: [README.md](../README.md)
- 后端文档: [backend/README.md](../backend/README.md)
- 前端文档: [frontend/README.md](../frontend/README.md)
