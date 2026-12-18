# Docker 后端镜像架构约定（x86_64 默认 / arm64 可选）

## 约定
- 后端 Docker 基础镜像由 `.env` 的 `DOCKER_IMAGE_ARCH` 选择，默认 `x86`（保持原 x86_64 镜像与行为，避免覆盖现有配置）：
  - `x86`（默认）：`maven:3.9-amazoncorretto-21-alpine`（builder）+ `alpine/java:21-jre`（runtime）
  - `arm64`（Apple Silicon / ARM 服务器）：`maven:3.9-eclipse-temurin-21-alpine`（builder）+ `eclipse-temurin:21-jre-alpine`（runtime）
- `backend/Dockerfile` 用多个多阶段 target 表达变体；**默认变体放在最后**，裸 `docker build`（不带 `--target`）产出默认架构。
- `docker-compose.yml` 通过 `build.target: ${DOCKER_IMAGE_ARCH:-x86}` 选择 target。
- 两个变体的构建步骤、非 root 用户、健康检查、ENTRYPOINT 必须一致，只允许基础镜像不同。
- PostgreSQL / Nginx / Node 等镜像本身多架构，不需要切换。

## 在线更新 sidecar 约定
- 默认 `docker-compose.yml` 包含 `updater` 服务（镜像 `${IMAGE_REGISTRY:-ghcr.io}/ortony/smart-resume-updater:latest`，build context `./updater`）；它需要挂载 `./:/deploy` 与 `/var/run/docker.sock`。
- `updater` 镜像保持固定 `latest` 标签（不随 `APP_VERSION` 变化），避免 `update.sh` 的 `docker compose up -d --no-build` 在更新过程中重建 sidecar；发布工作流负责构建推送多架构 `latest`。
- 修改 compose 挂载/镜像结构时，检查 `updater/sidecar-updater.sh` 的宿主目录发现（inspect 自身 `/deploy` mount source）与 `COMPOSE_PROJECT_NAME` 传递仍然成立，确保不会产生新的 Compose 项目或数据卷。
- 更新侧脚本/镜像后同步更新 `README.md`、`README.zh-CN.md`、`docker/README.md` 与 `.trellis/spec/backend/online-update.md`。

## 修改时的检查清单
- [ ] 新增架构支持时，**不要直接替换**已有默认镜像；用配置项/变体切换，默认值保持不变。
- [ ] `.env.example` 增加/更新配置项注释，写明每个取值对应镜像与适用主机。
- [ ] `README.md`、`README.zh-CN.md`、`docker/README.md` 同步说明。
- [ ] 验证：`docker compose config` 在默认与切换值下解析出的 target 正确；有条件时 `docker build --target ...`；无 Docker 守护进程时做静态核对并在报告说明。
