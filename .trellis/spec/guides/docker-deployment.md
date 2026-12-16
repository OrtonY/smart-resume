# Docker 后端镜像架构约定（x86_64 默认 / arm64 可选）

## 约定
- 后端 Docker 基础镜像由 `.env` 的 `DOCKER_IMAGE_ARCH` 选择，默认 `x86`（保持原 x86_64 镜像与行为，避免覆盖现有配置）：
  - `x86`（默认）：`maven:3.9-amazoncorretto-21-alpine`（builder）+ `alpine/java:21-jre`（runtime）
  - `arm64`（Apple Silicon / ARM 服务器）：`maven:3.9-eclipse-temurin-21-alpine`（builder）+ `eclipse-temurin:21-jre-alpine`（runtime）
- `backend/Dockerfile` 用多个多阶段 target 表达变体；**默认变体放在最后**，裸 `docker build`（不带 `--target`）产出默认架构。
- `docker-compose.yml` 通过 `build.target: ${DOCKER_IMAGE_ARCH:-x86}` 选择 target。
- 两个变体的构建步骤、非 root 用户、健康检查、ENTRYPOINT 必须一致，只允许基础镜像不同。
- PostgreSQL / Nginx / Node 等镜像本身多架构，不需要切换。

## 修改时的检查清单
- [ ] 新增架构支持时，**不要直接替换**已有默认镜像；用配置项/变体切换，默认值保持不变。
- [ ] `.env.example` 增加/更新配置项注释，写明每个取值对应镜像与适用主机。
- [ ] `README.md`、`README.zh-CN.md`、`docker/README.md` 同步说明。
- [ ] 验证：`docker compose config` 在默认与切换值下解析出的 target 正确；有条件时 `docker build --target ...`；无 Docker 守护进程时做静态核对并在报告说明。
