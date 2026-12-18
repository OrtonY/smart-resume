# 优化在线更新自动执行、版本提示交互与知识库上传提示

## 背景

1. 当前 Docker Compose 部署后，`update-state/updater.installed` 不存在，后端判定为 `manual` 模式；点击更新只能看到需要手动执行 `./update.sh vX.Y.Z` 的提示，无法由系统自动完成更新。
2. 系统设置「版本更新」卡片使用整块 `Alert` 展示检查结果、可用更新、手动命令与更新进度，会把下方修改密码表单整体往下挤，交互不够轻量。
3. 知识库上传弹窗底部有整块「上传说明」`Alert`，占用弹窗高度，选择文件后文件列表容易被挤出/遮挡看不到。

## 目标

### 需求 1：Docker 部署后在线更新自动完成（无需手动执行脚本）

- 在 `docker-compose.yml` 中新增常驻 `updater` sidecar 服务（`smart-resume-updater`）：
  - 镜像：`${IMAGE_REGISTRY:-ghcr.io}/ortony/smart-resume-updater:latest`，`build.context: ./updater`，Dockerfile 基于 Alpine，安装 `bash`、`docker-cli`、`docker-cli-compose`、`coreutils`、`findutils`、`gzip`、`curl`、`sed`、`grep`，复制并运行 `updater/sidecar-updater.sh`。
  - 卷挂载：`./:/deploy`（完整部署目录）与 `/var/run/docker.sock:/var/run/docker.sock`；`restart: unless-stopped`。
  - 启动时创建 `update-state/` 并 `chmod 777`（保证 backend 非 root 用户可写 `request.json`），写入 `update-state/updater.installed` 标记，使后端自动进入 `updater` 模式（无需额外环境变量）。
  - 轮询 `update-state/request.json`（约 2 秒）：无 `update.lock` 时通过 Docker socket 启动一个**独立的一次性助手容器**（同一镜像，覆盖 entrypoint；将宿主机部署目录按**相同绝对路径**挂载、挂载 docker socket、设置 `COMPOSE_PROJECT_NAME` 为当前 Compose 项目名、工作目录为宿主机部署目录），执行宿主机上的 `updater/updater.sh --once`。
  - 助手容器独立于 sidecar，更新过程中即使 sidecar 被 Compose 重建也不会中断更新；`updater/updater.sh` 复用既有请求校验、调用 `update.sh <version> --yes`、状态写入与 `request.json` 清理逻辑。
- Compose 中 backend 增加对 `updater` 的 `depends_on`（`condition: service_started`），不引入循环依赖。
- 发布工作流 `.github/workflows/release-images.yml` 新增 `updater` 镜像任务，构建并推送多架构（linux/amd64, linux/arm64）`ghcr.io/<owner>/smart-resume-updater:latest`，并纳入 Release 依赖。
- 保留现有主机侧 systemd timer / 手动 `update.sh` 作为兜底；更新 README、README.zh-CN、docker/README 说明 Docker 部署默认自动更新，以及需要重新同步 `docker-compose.yml`/`updater/` 的升级说明。
- 验收：
  - `docker compose up -d` 后 `smart-resume-updater` 正常运行并生成 `update-state/updater.installed`；
  - 系统设置点击更新 → 确认后不出现「需要手动执行更新」，界面进入更新进度并最终成功；
  - 脚本通过 `bash -n` 语法检查；无 Docker 守护进程时完成静态配置核对并在报告中注明。

### 需求 2：版本更新卡片改为图标 + 悬浮/聚焦 Popover 展示

- 去除卡片内所有会把下方表单往下挤的内联 `Alert`（检查错误、已是最新、发现新版本、请求错误、手动命令、更新进度等）。
- 布局固定为两行，高度不随状态变化：
  - 当前版本行：`当前版本: vX.Y.Z (构建于 ...)`；在其右侧显示一个小状态图标（更新进度/错误/手动命令状态存在时出现），鼠标悬浮或键盘聚焦时用 `Popover` 展示进度信息（当前状态、目标版本、消息、开始/结束时间、等待/失败提示等）。
  - 检查更新行：保留「检查更新」按钮，结果图标紧邻按钮右侧：
    - 发现新版本：显示小图标，悬浮/聚焦 Popover 展示新版本信息（版本号、发布时间、更新说明或无说明提示、Release 链接），弹框**底部包含「更新」按钮**（点击走既有确认弹窗与提交流程）；
    - 已是最新：显示成功小图标，Popover 展示 `已是最新版本 vX`；
    - 检查失败：显示错误小图标，Popover 展示错误信息；
    - 手动模式命令：在状态图标 Popover 内展示命令、复制按钮与提示。
- 图标使用可聚焦按钮（如 `Button type="text" shape="circle" size="small"` 加 `aria-label`），`Popover` 使用 `trigger={['hover', 'focus', 'click']}`；Popover 内容限制宽度并允许更新说明区域滚动，避免溢出。
- 颜色使用 Ant Design `theme.useToken()` 语义色，适配明暗主题。
- 更新 `frontend/src/i18n/locales/zh-CN/system.json` 与 `en-US/system.json` 新增图标无障碍文案（保留既有文案 key 兼容）。
- 验收：类型检查、lint、build 通过；卡片在已是最新/有新版本/检查失败/更新中/更新完成/手动模式各状态下均不改变表单布局高度。

### 需求 3：知识库上传弹窗提示改为顶部小图标 Popover

- `KnowledgeUploadModal` 移除底部整块「上传说明」`Alert`，改为在顶部字段标签旁放置小型 `!` 图标按钮（`ExclamationCircleOutlined`），鼠标悬浮或键盘聚焦时 Popover 展示原有上传说明（上传限制 + 隐私提示）。
- 拖拽上传卡片（Dragger）收紧 padding、图标与文字尺寸；整体上传表单放大：弹窗宽度 `640 → 820`、内容区 padding 与字号适当增大，移除弹窗 body 的固定 maxHeight，避免出现上下双重滚动条；文件列表内部纵向滚动并隐藏横向溢出，文件名过长时省略/换行显示，保证列表完整可见。
- Popover 增加 `aria-label`，可访问性良好；文件列表区域不再被说明块挤压，选择文件后可正常看到文件列表。
- 保留校验错误提示（仅在出错时显示）与提交/取消交互不变；同步检查 `.knowledge-upload` 相关样式，必要时调整文件列表可见高度。
- 验收：类型检查、lint、build 通过；上传弹窗选择文件后文件列表可见，提示信息通过顶部 `!` 图标悬浮/聚焦查看。

- 多文件场景优化：已选择文档后 Dragger 收起为单行「点击或拖拽继续添加文档（可多选）」小条，仍可继续点击/拖拽添加；关闭 AntD 内置文件列表（`showUploadList={false}`），改为自绘两段式布局：
  - 上半部分固定为拖拽上传控件（标题、提示、Dragger）；
  - 下半部分固定出「待上传文件」面板（`flex: 1; min-height: 110px`）：含数量标签/清空按钮与文件网格列表（`auto-fit minmax(280px, 1fr)`，窄屏自动单列），每项显示回形针图标、省略号文件名与移除按钮；无文件时显示空态文案；
  - 弹窗 body 高度固定约半屏（`clamp(300px, calc(52dvh - 100px), 470px)`，flex 列 + overflow hidden），文件数量超出时只在下方文件列表内部纵向滚动，不会挤压或覆盖 footer 按钮。

## 非目标

- 不改动版本检查/限流/重定向解析逻辑与 `update.sh` 的备份、回滚安全规则。
- 不改变后端 `/api/system/update/*` 接口契约。
- 不修改与本次无关的已存在未跟踪文件（如 `.workbuddy/`、本地 `backend/data/` 等）。

## 验收与检查

- 后端测试：`backend/mvnw test`（或至少 `SystemUpdateServiceTest`）；本次不预期修改后端业务代码（除非发现模式判定需要兼容）。
- 前端：`npm run lint`、`npm run build`（含 `tsc -b`）。
- 脚本：`bash -n` 检查 `updater/sidecar-updater.sh`、`updater/updater.sh`、`update.sh`、`updater/install-systemd.sh`；YAML 语法检查 `docker-compose.yml` 与 release workflow。
- 文档与 `.trellis/spec` 同步更新。

## 补充需求（知识库卡片交互）

1. **卡片操作按钮同行**：全屏下知识库卡片「查看详情 / 上传 / 重建索引 / 删除」四个按钮保持同一行；压缩按钮内边距、图标与字号（padding-inline 5px、12px 字号/图标、图标间距 4px、Space 列间距 4px），仍保留完整文案与危险态删除按钮。
2. **索引重建完成提示**：点击重建索引提交后记录 `baseId → jobId` 监听；轮询/刷新拿到最新任务状态后，若该任务 `SUCCESS` 弹出「索引重建完成」success toast，`FAILED` 弹出「重建索引失败」error toast，并移除监听，避免重复提示。
3. **隐藏建索引技术细节**：卡片与详情弹窗不再展示后端 `job.message` 原文（如 `Indexed N chunks (N embedded, mode=FULL) warnings:...`）；`REINDEX` 或 totalFiles=0 的任务不再显示「已处理 0 / 0 个文件」；仅 `FAILED` 时显示友好文案「处理失败，请检查文件后重试」。

- 文案统一为「构建」表达：卡片与详情弹窗的任务状态不再显示「重建索引 / 代码入库」等技术任务类型及状态 tag，而由 `getKnowledgeJobDisplayKey(status)` 统一显示「构建中 / 构建完成 / 构建失败」；重建索引提交提示改为「已开始重新构建」，完成后 toast 为「构建完成」，失败为「构建失败」，任务失败提示为「构建失败，请检查文件后重试」。

- 详情弹窗列表按类型互斥展示：`CODE` 仅显示「文件」区域（含浏览按钮与文件列表），`DOCUMENT` 仅显示「文档」区域，避免同一知识库同时出现文件和文档造成疑惑。
