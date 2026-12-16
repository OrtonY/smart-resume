# 更新检查改为 releases/latest 302 + 限流恢复时间 + 版本卡片布局优化

## 背景

- 当前在线更新检查在后端 `SystemUpdateService` 和 `update.sh` 中调用 GitHub REST API `GET https://api.github.com/repos/<repo>/releases/latest`，匿名请求受 60 次/小时/IP 限制；已做 10 分钟缓存，但仍依赖 API 配额和可选 Token。
- 需求：改为请求网页端点 `GET https://github.com/<repo>/releases/latest`，解析 302 `Location` 得到最新 tag；并在被限流时尊重 `Retry-After` / `x-ratelimit-reset`，记录恢复时间，期间直接返回缓存或友好提示、不再发起请求。
- 前端系统设置「版本更新」卡片中，点击「检查更新」后的结果目前换行显示在按钮下方，希望改为显示在按钮右侧，整体更友好。

## 目标

1. **最新版本获取改为 302 解析（后端 + update.sh）**
   - 后端请求 `{webBaseUrl}/{githubRepo}/releases/latest`，禁用自动跟随重定向，读取 `Location` 头（支持 301/302/303/307/308），提取 `/releases/tag/<tag>` 的最后一段作为最新版本。
   - 校验 tag 可被 `UpdateVersionComparator.isParsable` 解析；非法或缺失 `Location` 返回 `error.update.invalidResponse`（502）。
   - `releaseUrl` 构造为 `{webBaseUrl}/{githubRepo}/releases/tag/{tag}`；`releaseName` / `releaseNotes` / `publishedAt` 不再可从重定向获得，返回 null（前端已有兜底文案）。
   - 配置：`UpdateProperties` 用 `webBaseUrl`（默认 `https://github.com`，环境变量 `SMART_RESUME_UPDATE_WEB_BASE_URL`）替换 `apiBaseUrl`；移除不再使用的 `githubToken` 及 `SMART_RESUME_UPDATE_GITHUB_TOKEN`、`SMART_RESUME_UPDATE_API_BASE_URL` 配置（application.yml、docker-compose.yml、.env.example、update.sh 文案、README 文档同步）。
   - 请求头保留 `Accept`、`User-Agent: smart-resume-updater`，不再发送 `Authorization`。
   - `update.sh` 的 `find_latest_tag` 改为请求 `https://github.com/<repo>/releases/latest`（不跟随重定向）并从 `Location` 解析 tag，兼容 curl 与 wget；支持 `UPDATE_GITHUB_REPO` / `UPDATE_GITHUB_WEB_BASE_URL` 覆盖。

2. **尊重 Retry-After / x-ratelimit-reset**
   - 后端收到 429，或 403 且响应体现限流（`x-ratelimit-remaining: 0`、`retry-after`、`x-ratelimit-reset` 或响应体含 rate limit 字样）时，解析恢复时间：
     - `Retry-After`：支持秒数或 HTTP-date；
     - 否则 `x-ratelimit-reset`（Unix 秒）；
     - 都没有则默认 `now + 60s`。
   - 记录内存态 `rateLimitedUntil`；在恢复时间之前：
     - 若存在缓存结果（含已过期缓存），直接返回该缓存（`cached=true`），不发起网络请求；
     - 若无缓存，抛出 429 `error.update.rateLimited` 友好提示，不发起网络请求。
   - 恢复时间之后允许重新请求；请求成功时清除限流状态。
   - `force=true` 在限流窗口内同样不得绕过限流发起请求。
   - 首次收到限流响应时：有缓存则返回缓存并记录恢复时间；无缓存则记录并返回 429 错误。
   - 前端已有 429 错误提示与 Alert，无需新增字段；确认提示可读。

3. **版本更新卡片 UI 优化**
   - `VersionUpdateCard` 中「检查更新」按钮与检查结果/错误信息处于同一行：结果信息显示在按钮右侧，而不是换行显示在按钮下方。
   - 保持更新说明、发布时间、Release 链接、更新按钮、手动更新命令、更新进度等既有功能与文案不变，布局在窄屏下不溢出。

4. **测试与验证**
   - 更新 `SystemUpdateServiceTest`：302 Location 解析、非法/缺失 Location、不发送 Authorization、429/403 限流窗口内不再请求、限流期间返回缓存、恢复后重新请求、Retry-After 与 x-ratelimit-reset 解析。
   - 后端运行 `./mvnw.cmd test`（或项目既有 Maven 测试命令）。
   - 前端运行 typecheck / lint / build（按 package.json 脚本）。
   - `bash -n update.sh` 等脚本语法检查；必要时用本地 mock 验证重定向解析。

## 非目标

- 不改动更新执行流程（备份、拉取镜像、健康检查、回滚）、updater/systemd timer 逻辑。
- 不改动 GitHub Actions 发布工作流与 GHCR 镜像命名。
- 不提交、不推送、不归档任务；等用户验收后再进入收尾（Phase 3.3/3.4/3.5、finish-work）。
- 不触碰工作区中与本任务无关的已修改文件（如 package-lock.json）。

## 验收标准

- 检查更新请求目标为 `https://github.com/OrtonY/smart-resume/releases/latest`（可通过 `SMART_RESUME_UPDATE_WEB_BASE_URL` 覆盖），302 解析得到最新版本并正确比较。
- 限流时记录恢复时间，窗口内不再请求 GitHub；有缓存返回缓存，无缓存返回 429 友好提示。
- 限流窗口结束后可恢复请求；成功请求清除限流状态。
- 版本更新卡片点击「检查更新」后，检查结果/错误显示在按钮右侧同一行。
- 相关单测、前端检查通过，文档与配置说明同步更新。
