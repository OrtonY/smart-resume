# Docker 后端镜像双架构支持（默认 x86，可选 arm64）

## 背景
GitHub PR #74（分支 `feature/arm64-support` → `develop`）当前把 `backend/Dockerfile` 的两处基础镜像直接替换：

- `maven:3.9-amazoncorretto-21-alpine` → `maven:3.9-eclipse-temurin-21-alpine`
- `alpine/java:21-jre` → `eclipse-temurin:21-jre-alpine`

这会覆盖现有 x86 配置，对原本可用的 x86 用户是行为变更。owner 要求两个架构都支持：在 `.env.example` 新增配置项指出 Docker 需下载的依赖镜像版本，默认保持 x86；同时支持 arm64；README 补充说明；所有改动补充进当前 PR #74。

## 目标
1. Docker 部署同时支持 x86_64（默认，保持现有镜像/行为）与 arm64（Apple Silicon / ARM 服务器）。
2. 通过 `.env` 中**一个**配置项切换后端基础镜像：默认 `x86`，可选 `arm64`。
3. 文档补充：`.env.example` 注释、`README.md`、`README.zh-CN.md`、`docker/README.md`。
4. 改动提交并推送到 `feature/arm64-support`，更新 PR #74。

## 设计
- 配置项：`.env.example` 新增
  ```
  DOCKER_IMAGE_ARCH=x86
  ```
  取值：`x86`（默认）/ `arm64`。注释写明两个取值分别对应的后端基础镜像，以及 PostgreSQL / Nginx / Node 镜像本身已多架构、无需切换。
- `backend/Dockerfile`：保留 x86 原有两镜像，新增 arm64 变体（即 PR #74 用的 temurin 镜像）：
  - x86：`maven:3.9-amazoncorretto-21-alpine`（builder）+ `alpine/java:21-jre`（runtime）
  - arm64：`maven:3.9-eclipse-temurin-21-alpine`（builder）+ `eclipse-temurin:21-jre-alpine`（runtime）
  - 两个变体的构建步骤、非 root 用户、健康检查、ENTRYPOINT 必须一致（仅镜像不同）。
  - 通过多阶段 target 选择（最终阶段名建议 `x86`、`arm64`）；不带 target 的裸 `docker build` 默认产出 x86（把 x86 最终阶段放在最后，或等效做法）。实现方式可选：多阶段 target，或 ARG 默认镜像名 + compose 传参——只要满足「一个 env 配置项切换」与「默认 x86」。
- `docker-compose.yml` 的 `backend.build` 增加 `target: ${DOCKER_IMAGE_ARCH:-x86}`（保留原有 `args` / `MAVEN_OPTS`）。
- `docker-compose.dev.yml` 只启动 database，无需改动。
- 文档：
  - `README.md` 的 Docker 段落补充：ARM64 主机在 `.env` 设置 `DOCKER_IMAGE_ARCH=arm64`；默认 x86 无需修改。
  - `README.zh-CN.md` 同上。
  - `docker/README.md` 的配置项表新增 `DOCKER_IMAGE_ARCH`，并加一小段「ARM64 支持」说明。

## 非目标
- 不改 `frontend/Dockerfile`，不改 PostgreSQL / Nginx / Node 镜像。
- 不改变 x86 默认行为（默认仍使用 `maven:3.9-amazoncorretto-21-alpine` 与 `alpine/java:21-jre`）。
- 不修改 `.env.example` 其他既有项语义。

## 验收
- [ ] `.env.example` 含 `DOCKER_IMAGE_ARCH=x86` 及清晰注释（x86 / arm64 各用什么镜像）。
- [ ] `docker-compose.yml` 的 backend build 用 `${DOCKER_IMAGE_ARCH:-x86}` 选择 target，默认 x86。
- [ ] `backend/Dockerfile` 同时包含 x86 与 arm64 两个可用 target：x86 使用原有两镜像，arm64 使用两个 temurin 镜像；两者步骤一致；默认构建为 x86。
- [ ] 静态验证：`DOCKER_IMAGE_ARCH=arm64 docker compose config`（或解析 compose 文件）能解析出 arm64 target；默认解析出 x86；无 docker 环境时用文档化的静态检查并在报告说明。
- [ ] `README.md`、`README.zh-CN.md`、`docker/README.md` 已补充说明。
- [ ] 改动已提交并 `git push origin feature/arm64-support` 更新 PR #74（不 force push）；未提交两个无关的 `package-lock.json` 改动。

## 边界
- 只改：`backend/Dockerfile`、`docker-compose.yml`、`.env.example`、`README.md`、`README.zh-CN.md`、`docker/README.md`（可选 `docker/FILES.md`）及本任务文件。
- 不动其他代码、不动前端/后端 Java。

## 提交与 PR
- 在 `D:/Project/IDEA/study/smart-resume` 的 `feature/arm64-support` 分支上 commit 并推送 `git push origin feature/arm64-support`，把改动补进 PR #74。
- 不要提交现有未提交的 `browser-extension/package-lock.json`、`frontend/package-lock.json` 修改。
