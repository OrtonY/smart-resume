# Smart Resume

[English](./README.md)

Smart Resume 是一个支持多用户的私有化简历工作台，用于创建、优化、分享、导出简历，并结合 AI 完成简历评分、翻译和模拟面试。项目由 Spring Boot 后端与 React + Vite 前端组成，覆盖账号访问、结构化编辑、实时预览、模板管理、公开分享、PDF 导出、投递记录和面试练习等完整流程。

## 核心亮点

- 多用户登录与注册，支持管理员控制公开注册开关
- 简历工作台支持创建、编辑、复制、删除、恢复、版本管理和分享
- 结构化编辑器支持实时预览、A4 预览、模块设置和模板管理
- 支持 AI 提供方配置、简历对话、简历评分、简历翻译和面试辅助
- 面试工作台支持目标公司信息、AI 回答建议、对话历史和面试报告
- 支持记录求职投递和简历交付进度
- BOSS 直聘浏览器插件支持抓取岗位信息、保存投递记录和生成 AI 求职信
- 提供两种 PDF 导出方式：
  - 浏览器端快速导出：基于 `html2canvas` 和 `jspdf`
  - 服务端高质量导出：基于 Playwright 和 Chromium

## 产品截图

### Web 端体验

#### 访问与工作台

| 登录 | 简历首页 |
|---|---|
| <img src="./docs/web/login.png" alt="Web 登录" width="420"> | <img src="./docs/web/resume-homepage.png" alt="Web 简历首页" width="420"> |

| AI 配置 | 回收站 |
|---|---|
| <img src="./docs/web/AI-config.png" alt="Web AI 配置" width="420"> | <img src="./docs/web/Recycle.png" alt="Web 回收站" width="420"> |

#### 简历编辑与预览

| 简历编辑器 | A4 预览 |
|---|---|
| <img src="./docs/web/resume-edit.png" alt="Web 简历编辑器" width="420"> | <img src="./docs/web/resume-a4-preview.png" alt="Web A4 简历预览" width="420"> |

| 简历对话 | 简历翻译 |
|---|---|
| <img src="./docs/web/resume-chat.png" alt="Web 简历对话" width="420"> | <img src="./docs/web/resume-translate.png" alt="Web 简历翻译" width="420"> |

| 评分概览 | 评分详情 | 评分建议 |
|---|---|---|
| <img src="./docs/web/resume-score1.png" alt="Web 简历评分概览" width="300"> | <img src="./docs/web/resume-score2.png" alt="Web 简历评分详情" width="300"> | <img src="./docs/web/resume-score3.png" alt="Web 简历评分建议" width="300"> |

| 简历版本 | 简历分享 | 分享详情 |
|---|---|---|
| <img src="./docs/web/resume-version.png" alt="Web 简历版本" width="300"> | <img src="./docs/web/resume-share.png" alt="Web 简历分享" width="300"> | <img src="./docs/web/resume-share-detail.png" alt="Web 分享详情" width="300"> |

#### 模板与投递

| 模板首页 | 模板编辑器 | 简历导入 |
|---|---|---|
| <img src="./docs/web/template-homepage.png" alt="Web 模板首页" width="300"> | <img src="./docs/web/template-edit.png" alt="Web 模板编辑器" width="300"> | <img src="./docs/web/template-resume-import.png" alt="Web 从模板导入简历" width="300"> |

| 投递记录 |
|---|
| <img src="./docs/web/submission.png" alt="Web 投递记录" width="420"> |

#### 面试练习

| 面试首页 | 面试对话 |
|---|---|
| <img src="./docs/web/interview-homepage.png" alt="Web 面试首页" width="420"> | <img src="./docs/web/interview-chat.png" alt="Web 面试对话" width="420"> |

| AI 回答 | 面试报告 1 | 面试报告 2 |
|---|---|---|
| <img src="./docs/web/interview-ai-answer.png" alt="Web 面试 AI 回答" width="300"> | <img src="./docs/web/interview-report1.png" alt="Web 面试报告概览" width="300"> | <img src="./docs/web/interview-report2.png" alt="Web 面试报告详情" width="300"> |

### Mobile 端体验

#### 访问与工作台

| 登录 | 简历首页 | AI 配置 |
|---|---|---|
| <img src="./docs/mobile/login.png" alt="Mobile 登录" width="220"> | <img src="./docs/mobile/resume-homepage.png" alt="Mobile 简历首页" width="220"> | <img src="./docs/mobile/AI-config.png" alt="Mobile AI 配置" width="220"> |

| 回收站 | 投递记录 | 简历设置 |
|---|---|---|
| <img src="./docs/mobile/Recycle.png" alt="Mobile 回收站" width="220"> | <img src="./docs/mobile/submission.png" alt="Mobile 投递记录" width="220"> | <img src="./docs/mobile/resume-settings.png" alt="Mobile 简历设置" width="220"> |

#### 简历编辑与分享

| 简历编辑器 | 简历预览 | 简历对话 |
|---|---|---|
| <img src="./docs/mobile/resume-edit.png" alt="Mobile 简历编辑器" width="220"> | <img src="./docs/mobile/resume-preview.png" alt="Mobile 简历预览" width="220"> | <img src="./docs/mobile/resume-chat.png" alt="Mobile 简历对话" width="220"> |

| 评分概览 | 评分详情 | 分享详情 |
|---|---|---|
| <img src="./docs/mobile/resume-score1.png" alt="Mobile 简历评分概览" width="220"> | <img src="./docs/mobile/resume-score2.png" alt="Mobile 简历评分详情" width="220"> | <img src="./docs/mobile/resume-share-detail.png" alt="Mobile 分享详情" width="220"> |

| 版本列表 | 版本详情 |
|---|---|
| <img src="./docs/mobile/resume-version1.png" alt="Mobile 简历版本列表" width="220"> | <img src="./docs/mobile/resume-version2.png" alt="Mobile 简历版本详情" width="220"> |

#### 模板与面试

| 模板首页 | 模板编辑器 |
|---|---|
| <img src="./docs/mobile/template-homepage.png" alt="Mobile 模板首页" width="220"> | <img src="./docs/mobile/template-edit.png" alt="Mobile 模板编辑器" width="220"> |

| 面试首页 | 目标公司 | 面试对话 |
|---|---|---|
| <img src="./docs/mobile/interview-homepage.png" alt="Mobile 面试首页" width="220"> | <img src="./docs/mobile/interview-target-company.png" alt="Mobile 目标公司" width="220"> | <img src="./docs/mobile/interview-chat.png" alt="Mobile 面试对话" width="220"> |

| AI 回答 | 面试报告 |
|---|---|
| <img src="./docs/mobile/interview-ai-answer.png" alt="Mobile 面试 AI 回答" width="220"> | <img src="./docs/mobile/interview-report.png" alt="Mobile 面试报告" width="220"> |

### 浏览器插件

| 登录 | 服务地址 |
|---|---|
| <img src="./docs/extension/login.png" alt="浏览器插件登录" width="220"> | <img src="./docs/extension/url-config.png" alt="浏览器插件服务地址配置" width="220"> |

| 岗位抓取 | AI 求职信 |
|---|---|
| <img src="./docs/extension/control-page.png" alt="浏览器插件 BOSS 岗位抓取" width="420"> | <img src="./docs/extension/ai-cover-letter.png" alt="浏览器插件 AI 求职信" width="420"> |

## 技术栈

### 后端

- Java 21
- Spring Boot 3.5.14
- PostgreSQL
- Flyway
- MyBatis-Flex
- Spring AI
- Playwright 1.60.0，用于高质量 PDF 导出

### 前端

- React 19.2
- TypeScript
- Vite 8
- Ant Design 6
- React Router 7
- `html2canvas` 和 `jspdf`，用于浏览器端快速 PDF 导出

### 浏览器插件

- TypeScript
- Vite
- Chrome extension APIs

## 仓库结构

```text
smart-resume/
|-- backend/   Spring Boot API、数据库迁移、领域服务和 PDF 导出
|-- browser-extension/  BOSS 直聘岗位抓取与求职信生成浏览器插件
|-- docs/      README 截图与辅助资源
|-- frontend/  工作台、编辑器、分享页、模板和面试流程前端应用
`-- .trellis/  项目流程、规范与任务记录
```

## 快速开始

### 环境要求

- Java 21
- Node.js 20.19+ 和 npm
- PostgreSQL

如需使用 AI 功能，还需要以下任意一种：

- OpenAI 兼容接口的 API Key
- DeepSeek API Key
- 本地 Ollama 服务

### 1. 克隆仓库

```bash
git clone <your-repo-url>
cd smart-resume
```

### 2. 准备 PostgreSQL

创建名为 `smart_resume` 的数据库：

```sql
CREATE DATABASE smart_resume;
```

后端默认配置如下：

- 数据库地址：`jdbc:postgresql://localhost:5432/smart_resume`
- 用户名：`postgres`
- 密码：`postgres`
- 后端端口：`8080`

可以通过环境变量覆盖：

```bash
export SMART_RESUME_DB_URL=jdbc:postgresql://localhost:5432/smart_resume
export SMART_RESUME_DB_USERNAME=postgres
export SMART_RESUME_DB_PASSWORD=postgres
export SMART_RESUME_BACKEND_PORT=8080
export SMART_RESUME_TOKEN_SECRET=change-this-secret
```

如果使用 PowerShell，请用 `$env:NAME='value'` 代替 `export`。

### 3. 安装前端依赖

```bash
cd frontend
npm install
cd ..
```

## 启动项目

### 方式 A：Docker 部署（生产环境推荐）

一键部署完整技术栈（PostgreSQL 17.6、Spring Boot 3、React、Nginx）：

```bash
# 复制环境变量配置文件
cp .env.example .env

# 编辑配置（生产环境请务必修改密码和密钥）
vim .env

# 使用 Docker Compose 部署
docker-compose up -d
```

也可以运行部署辅助脚本，它会在需要时创建 `.env`、检查端口和 HTTPS 证书，然后启动完整服务：

```bash
./deploy.sh
```

默认访问地址为 `http://localhost`；如果在 `.env` 中配置了 `APP_DOMAIN` 或 HTTPS，则使用对应域名和协议访问。

**ARM64 主机（Apple Silicon / ARM 服务器）**：请在 `.env` 中设置 `DOCKER_IMAGE_ARCH=arm64`，后端将使用兼容 ARM64 的基础镜像构建。默认值 `x86` 保持原有 x86_64 镜像，x86_64 主机无需修改。

### RAG 知识库：内置 / 外部 MinerU 与外部 PostgreSQL

- 默认 `docker compose up -d` 会额外启动内置 `mineru` 服务（MinerU 3.4.5 CPU pipeline，仅内网 `http://mineru:8000`，不暴露宿主端口）；首次构建/首次解析 PDF 较慢，解析失败自动回退 PDFBox 并标记降级。GPU 模式只需把 `.env` 中的 `MINERU_DEVICE_MODE` 改为 `cuda`（需 NVIDIA GPU + Docker GPU 运行时），Compose 会自动启用内置 `mineru-gpu` 服务并跳过 CPU 服务；无需额外 override 文件。
- 外部 MinerU：只需在根目录 `.env` 设置 `SMART_RESUME_MINERU_BASE_URL=http://<host>:8000`，`docker compose up -d` 会自动跳过内置 `mineru` 服务（不再需要额外 override 文件）。
- 外部 PostgreSQL（需 `vector` + `pg_trgm`）：只需在 `.env` 设置 `SMART_RESUME_DB_URL`（以及 `SMART_RESUME_DB_USERNAME`、`SMART_RESUME_DB_PASSWORD`），`docker compose` 会自动停用内置 `database` 并让后端使用该连接串；后端启动前会做扩展/权限预检。`update.sh` 在外部数据库模式下跳过数据库容器/卷校验，`pg_dump`/`--restore-db` 改走连接串。
- 不配置这些变量时仍使用 Compose 内置数据库与内置 MinerU；外部数据库和外部 MinerU 可以只配置其中一个。
- `.env.example` 中的 `COMPOSE_PROFILES=...` 行负责根据 `SMART_RESUME_DB_URL` / `SMART_RESUME_MINERU_BASE_URL` / `MINERU_DEVICE_MODE` 自动选择生效的内置服务（db-internal / cpu / cuda），请保留；从旧版本升级时把 `MINERU_DEVICE_MODE` 与 `COMPOSE_PROFILES` 两行补到现有 `.env` 即可。

详细命令和环境变量见 [Docker 部署指南](docker/README.md)。

### 在线更新

推送 `v*` 标签时，`.github/workflows/release-images.yml` 会构建并推送多架构预构建镜像到 GitHub Container Registry（GHCR）：`ghcr.io/ortony/smart-resume-backend:<tag>` 与 `ghcr.io/ortony/smart-resume-frontend:<tag>`；镜像与 manifest 发布完成后，同一工作流会自动创建 GitHub Release 并生成发布说明。Compose 使用 `${IMAGE_REGISTRY:-ghcr.io}` 与 `${APP_VERSION:-v1.3.8}`，同时保留 `build:` 供本地与首次部署使用。

**前置准备**

- 建议将 GHCR 包设为 public；私有包需要在服务器登录：`docker login ghcr.io -u <github-user>`（使用带 `read:packages` 权限的 PAT）。
- 不要修改部署目录名或 Compose 项目名。默认项目名等于目录名，移动/重命名目录会生成新数据卷并导致数据丢失。

**在系统设置中检查与更新**

- 管理员在“系统设置”中可见“版本更新”卡片：当前版本、“检查更新”按钮；检查结果以小图标显示在按钮右侧，更新进度以小图标显示在当前版本右侧，鼠标悬浮或键盘聚焦图标时弹框展示详情（有新版本时弹框底部提供“更新”按钮），不会把下方表单往下挤。
- 检查更新由后端请求 `https://github.com/<repo>/releases/latest` 并解析重定向 `Location` 得到最新版本（可用 `SMART_RESUME_UPDATE_WEB_BASE_URL` 覆盖，默认 `https://github.com`，无需 Token）；遇 GitHub 限流时按 `Retry-After` / `x-ratelimit-reset` 等待恢复，期间不重复请求并返回已有缓存或提示稍后重试。
- Docker Compose 部署默认启动 `updater` sidecar（`smart-resume-updater`）：自动写入 `update-state/updater.installed`，点击“更新”并二次确认后写入 `update-state/request.json`，由 sidecar 启动独立作业容器调用 `update.sh` 自动完成备份、拉取镜像、切换版本、健康检查与失败回滚，无需手动执行脚本；界面轮询更新状态并在进度图标弹框中展示。
- `manual` 模式（未启用或未启动 updater，例如设置 `SMART_RESUME_UPDATE_UPDATER_ENABLED=false` 或直接运行后端源码）：点击“更新”后在进度图标弹框中展示可复制的 `./update.sh vX.Y.Z` 命令。
- 从旧版本升级的 Docker 部署需同步最新的 `docker-compose.yml`、`updater/`（含 `Dockerfile` 与 `sidecar-updater.sh`）后重新执行 `docker compose up -d`；`updater` 镜像使用独立固定标签 `latest`（发布工作流会同步构建推送多架构镜像），不会在更新时被重建打断当前任务。

**手动执行 `update.sh`**

```bash
cd /path/to/smart-resume
./update.sh v1.4.0            # 拉取目标版本镜像（省略 tag 则请求 GitHub releases/latest 重定向获取最新版本）
./update.sh v1.4.0 --no-pull  # 使用本地已有镜像
```

脚本会在 `update-state/update.lock` 加锁，记录当前 `APP_VERSION`、数据库容器 ID 以及 PostgreSQL 数据卷名与 CreatedAt，然后把 `.env`、`docker-compose.yml`、`docker/nginx/` 以及 `pg_dump --clean --if-exists` 数据库备份保存到 `backup/pre-<tag>-<时间>/`（保留最近 5 份）。随后只修改 `.env` 中的 `APP_VERSION=` 一行，执行 `docker compose pull`（`--no-pull` 时跳过）与 `docker compose up -d --no-build`（绝不执行 `down -v`），重建 nginx 以刷新上游容器地址，然后校验 database、backend `/actuator/health`、nginx `/health`、经 nginx 代理的 `/api/system/bootstrap` 与前端首页 `/` 均正常，并校验数据库容器 ID 与 PostgreSQL 数据卷名/CreatedAt 未变化，最后写入 `update-state/status.json`。失败时会恢复 `.env`、启动旧版本并刷新 nginx、等待健康并写入 `rolled_back`；不会自动回滚数据库数据。

**主机侧 updater（Docker Compose sidecar / 兜底 systemd timer）**

Docker Compose 部署自带 `smart-resume-updater` 服务（见 `docker-compose.yml` 的 `updater`），随 `docker compose up -d` 自动启动，无需额外安装。它挂载 Docker socket 与部署目录，检测到 `update-state/request.json` 后以相同宿主机路径启动一次性作业容器执行 `updater/updater.sh --once`，调用同一 `update.sh` 完成更新并清理请求。

不使用 Compose sidecar（例如仅运行后端源码，或需要完全关闭 Docker socket 权限）时，可改用主机侧 systemd timer 作为兜底：

```bash
sudo ./updater/install-systemd.sh --dry-run   # 预览将要生成的 unit
sudo ./updater/install-systemd.sh             # 安装并启用 30 秒轮询 timer
```

安装脚本会生成 `smart-resume-updater.service` 与 `smart-resume-updater.timer`，创建 `update-state/updater.installed`，并把 `update-state` 权限设为 `chmod 777` 以便后端容器写入请求。无 systemd 时可使用 cron：

```cron
* * * * * cd /path/to/smart-resume && ./updater/updater.sh --once >> backup/updater.log 2>&1
```

**恢复数据库备份（显式、破坏性操作）**

```bash
./update.sh --restore-db backup/pre-v1.4.0-20261216-100000/dump.sql.gz --yes
```

恢复前会先把当前数据库备份到 `backup/pre-restore-<时间>.sql.gz`，然后停止 backend，使用 `psql` 恢复指定 dump，最后重新启动 backend 并等待健康检查。未传 `--yes` 时需要交互输入确认。

**硬规则与限制**

- 绝不执行 `docker compose down -v`，绝不删除 `postgres_data` 数据卷。
- 不要移动/重命名部署目录，也不要修改 Compose 项目名。
- 更新只修改 `.env` 中的 `APP_VERSION` 一行；`.env` 其他配置、SSL 证书、`docker-compose.override.yml` 与本地 env 文件都会保留。
- 更新只替换镜像；如果新版本修改了 `docker-compose.yml` 或 Nginx 模板，需要手动同步后再更新。
- `update-state/status.json` 与 `update-state/request.json` 位于 `update-state/`（容器内挂载为 `/app/update-state`）。
- 本地验证在隔离的临时目录/项目中完成（详见 `.trellis/tasks/12-16-online-update/report.md`）；ARM64 镜像与 GitHub Actions 流程交由 CI 验证。

**发布流程（维护者）**

1. 在专用分支更新 `backend/pom.xml`、`frontend/package.json`、`browser-extension/package.json`（包括 lockfile 与默认 `APP_VERSION` 示例）中的版本号，并合并到 `develop`。
2. 发起并合并 `develop` 到 `master` 的发布 PR（`Release vX.Y.Z`），然后在发布提交上打标签并推送（`git tag v1.4.0 && git push origin v1.4.0`）。
3. 推送标签会触发 GitHub Actions：构建并推送 backend 的 `amd64`/`arm64` 镜像与 frontend 多架构镜像到 GHCR，生成 backend 的 `v1.4.0` 多架构 manifest；全部镜像任务成功后自动创建 GitHub Release 并生成发布说明。

详细部署说明请查看 [Docker 部署指南](docker/README.md)

### 方式 B：一键脚本

在项目根目录执行：

```bash
./start.sh
```

脚本会检查 Node.js 与 Java 版本、安装前端依赖、构建前端、把 `frontend/dist/` 同步到后端静态资源目录、安装并构建浏览器插件、构建后端 JAR、在缺失时安装 Playwright Chromium，然后同时启动 Vite 前端开发服务和后端服务。

前端默认访问地址为 `http://localhost:5173`，后端默认访问地址为 `http://localhost:8080`。

如果只想构建而不启动：

```bash
./build.sh
```

### 方式 C：开发模式

启动后端：

```bash
cd backend
./mvnw spring-boot:run
```

另开一个终端启动前端：

```bash
cd frontend
npm run dev
```

然后打开终端中输出的 Vite 地址，通常是 `http://localhost:5173`。

前端默认请求 `http://localhost:8080`。如果需要指向其他后端地址：

```bash
cd frontend
echo 'VITE_API_BASE_URL=http://localhost:8080' > .env.local
npm run dev
```

## 浏览器插件使用方式

BOSS 直聘助手是一个本地 Chrome/Edge 插件。它会读取当前打开的 BOSS 岗位页面，把抓取到的岗位信息发送到你的 Smart Resume 服务，并基于选中的简历创建投递记录或生成 AI 求职信。

### 构建与安装

1. 先启动 Smart Resume，可以使用一键脚本，也可以确保后端运行在 `http://localhost:8080`。
2. 如果已经执行过 `./start.sh` 或 `./build.sh`，插件会自动构建到 `browser-extension/dist`。如果只想单独构建插件：

```bash
cd browser-extension
npm install
npm run build
```

3. 打开 `chrome://extensions` 或 `edge://extensions`。
4. 开启开发者模式。
5. 选择“加载已解压的扩展程序”，并选择 `browser-extension/dist` 目录。

### 在 BOSS 直聘中使用

1. 打开 BOSS 直聘岗位页面，例如 `https://www.zhipin.com/web/geek/job*` 或 `https://www.zhipin.com/job_detail/*`。
2. 打开 Smart Resume BOSS Helper 插件。
3. 首次使用时填写 Smart Resume 服务地址，例如 `http://localhost:8080`，并保存配置。
4. 使用 Smart Resume 账号登录。
5. 选择一份简历。插件会从当前岗位页填充公司、岗位、JD、薪资、学历要求和工作时长备注。
6. 在同一个 BOSS 页面里切换不同岗位后，保存或生成前请点击插件里的“刷新”。
7. 点击“投递记录入库”可创建或复用 BOSS 投递记录；点击“生成求职信”可生成 AI 求职信。
8. 求职信生成后，可通过“职位信息 / 求职信”切换页返回查看，并重复复制已生成内容。

## 首次使用

1. 在浏览器中打开前端页面。
2. 使用默认管理员账号登录：用户名 `admin`，密码 `admin123`。
3. 登录后请立即在系统设置中修改默认密码。
4. 公开注册开启时，其他用户可以自行注册新账号。

## AI 提供方

AI 功能通过应用内界面配置。当前后端支持 OpenAI 兼容接口、DeepSeek 和 Ollama，主要用于简历对话、简历评分、简历翻译、面试生成、AI 回答建议和面试报告生成。

## PDF 导出说明

- 公开分享页支持无密码访问，也支持密码保护。
- 快速导出完全在浏览器端生成，输出为图片型 PDF。
- 高质量导出在后端通过 Playwright 和 Chromium 生成，输出真实文本、ATS 友好的 PDF。
- 开发模式下，如果尚未构建并复制 `frontend/dist/` 到后端静态资源目录，高质量导出可能返回 503。
- 前端还有单独的包级文档：[frontend/README.md](./frontend/README.md)。

## 友情链接

- [linux.do](https://linux.do) - 上L站，学AI
- [Trellis](https://github.com/mindfold-ai/Trellis) - 本项目使用的 AI 开发工作流工具

## 开源协议

Smart Resume 基于 Apache License 2.0 发布。完整协议见 [LICENSE](./LICENSE)，归属说明见 [NOTICE](./NOTICE)。
