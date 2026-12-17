# 知识库与 AI 配置体验优化

## Goal

针对 AI 配置、知识库管理页、上传/检索/详情/重建索引等 6 个实际使用痛点做一轮体验优化：消除表单被挤占和遮挡的问题，把检索测试收进弹窗，修复重建索引后旧错误信息残留的后端缺陷，并在详情中提供文件查看（代码仓库使用左目录 + 右文件视图），同时改善多知识库时的页面布局。

## 背景（已核查代码现状）

- **AI 配置模型列表**：`frontend/src/features/ai/components/AiResumeAssistant.tsx` 的 `ModelList` 直接渲染在 `Form.Item` 内（`<div style={{ marginTop: 8, ... }}>`），获取模型后会把下方表单整体向下挤。
- **检索测试**：`KnowledgeSearchPanel` 作为一张全宽 `Card` 常驻 `KnowledgeBasePage` 顶部，结果直接撑开页面，挤占知识库列表空间。
- **重建索引残留错误**：`KnowledgeBaseService.updateStatus()` 用 `entity.setErrorMessage(errorMessage); baseMapper.update(entity);`。MyBatis-Flex 的 `update(entity)` 默认忽略 `null` 字段，所以成功/处理中传入 `null` 时数据库里的旧 `error_message` 不会被清空；`KnowledgeIngestionService.indexDocuments()` 对 `knowledge_documents.error_message` 同样用 `documentMapper.update(document)` 置 `null`，同样无法清除旧的文档级错误。
- **上传表单**：`KnowledgeUploadModal` 内容较长（Dragger + 两个 Alert + 按钮都在 body 内），错误/校验使用全局 `message` toast 叠在弹窗上方；上传成功后 toast 与弹窗关闭存在叠加，表单容易被提示框遮挡。
- **查看详情**：`KnowledgeBaseDetailModal` 只展示 `files` / `documents` 的静态列表，没有查看文件内容的入口；后端也没有读取已存储仓库文件或文档提取内容的接口。
- **多知识库布局**：`knowledge-card-grid` 为 `repeat(auto-fill, minmax(320px, 1fr))`，卡片包含大块 job 面板、meta 行、统计块、错误 Alert 和操作区，整体高且重复信息多；多知识库时页面很长、卡片内部密度和留白不一致。

## Requirements

### 1. AI 配置：获取模型改为弹出式列表
- 对话配置与 Embedding 配置的「获取模型」按钮点击后调用 `listAiModels`，成功后以 **Popover 弹出层**展示可搜索的模型列表（贴在按钮/模型字段附近弹出，`getPopupContainer` 或默认 body portal 保证盖在 Modal 之上），不再在表单内联渲染 `ModelList`，表单高度不发生变化。
- 弹出层内保留搜索框与可滚动列表（最大高度约 220–260px）；点击某个模型后回填对应表单的 `modelName` 并关闭弹出层；点击外部或再次点击按钮可关闭。
- 获取结果为空 / 请求失败保持现有提示；切换 vendor 时清空已获取模型并关闭弹出层。
- 两个 Tab（对话 / Embedding）状态互不干扰。

### 2. 检索测试：收进弹出框，结果在弹窗内滚动
- 知识库页面不再常驻展示 `KnowledgeSearchPanel` 卡片，改为页头操作区的「检索测试」按钮，点击打开检索测试弹窗（复用现有检索逻辑与结果展示）。
- 弹窗内包含：知识库多选、查询输入、检索按钮、结果统计与命中列表（含展开全文/收起、score、位置、标签等现有能力）。
- 高度约束：桌面端弹窗整体不超过视口高度，弹窗 body 使用固定最大高度（如 `max-height: min(72vh, calc(100dvh - 220px))`）并且**仅结果区域内部滚动**，控件区保持可见；移动端沿用 `ResponsiveModal` 底部抽屉，内容不超出 92vh，结果区域内部可滚动。
- 无就绪知识库、未选择知识库、空查询、检索失败等状态保持友好提示；打开弹窗时可重置或保留上次结果（保持打开期间的状态，关闭后可重置）。
- 移除页面里原有的 `KnowledgeSearchPanel` 卡片，相关 CSS 调整为弹窗内布局。

### 3. 重建索引后清空旧错误信息
- 后端在知识库开始新的处理任务（上传 / 重建索引 `markBaseProcessing`）时清除 `knowledge_bases.error_message`；任务成功或部分成功且无新错误时 `error_message` 必须为 `NULL`（而非保留上一次运行的错误）。
- 文档入库 / 重建索引时，文档重新解析成功后 `knowledge_documents.error_message` 必须清空（包括从 `PARTIAL` 恢复正常为 `READY`）；失败时写入新的错误信息。
- 修复必须真正落库：通过显式更新（如 MyBatis-Flex `UpdateChain` / `UpdateEntity` + 明确置空，或 `update(entity, false)` 等不会忽略 null 的方式）写入 `NULL`，不能继续依赖默认忽略 null 的 `update(entity)`。
- 不改变其它字段「传 null 表示保持原值」的现有语义（如 `repoMap`、`embeddingModel` 等）。

### 4. 上传表单优化与防遮挡
- `KnowledgeUploadModal` 操作按钮（取消 / 上传）放入 `ResponsiveModal` 的固定 `footer`（移动端使用底部 footer），不再随内容滚动，也不会被 toast/内容遮挡；body 内容超长时内部滚动。
- 表单校验/文件类型错误改为弹窗内联 `Alert` 展示（不再用会覆盖弹窗的全局 `message` 弹窗报错）；上传成功时**先关闭弹窗再显示成功 toast**（或由页面层提示），避免提示框挡住表单。
- 精简表单视觉：限制/隐私说明合并为更紧凑的展示（可折叠或单条紧凑 Alert），已选文件列表设置合理最大高度并可滚动，整体在常见手机/桌面视口下不溢出、不遮挡按钮。
- 保留现有文件类型/大小校验、多选文档、单 zip 仓库、提交 loading 与防重复提交逻辑。

### 5. 查看详情内支持查看文件
- 后端新增受鉴权的只读接口（均需校验当前用户拥有该知识库，路径越权返回 400/404，不泄露他人数据）：
  - `GET /api/knowledge-bases/{id}/files/content?path=...`（CODE 类）：返回 `{ path, language, content, truncated, sizeBytes }`。`path` 仅允许知识库仓库目录下的普通文本文件，使用 `KnowledgeStorage.resolveUnder` 防止目录穿越；拒绝目录、二进制（含 NUL 或非文本）、不存在的文件；超大文件按上限截断并返回 `truncated=true`（如 512KB / 1MB 上限）。
  - `GET /api/knowledge-bases/{id}/documents/{documentId}/content`（DOCUMENT 类）：按 `chunk_index` 顺序聚合该文档已入库的分块文本返回 `{ id, filename, status, errorMessage, content }`，用于查看提取结果/切分内容；不重新触发 MinerU 解析。
  - 类型不匹配、文档不存在/不属于该知识库等返回明确错误（复用 `error.knowledge.*` 错误码与 i18n）。
- 前端详情弹窗：
  - 文件/文档标题区提供明确的查看入口（按钮或可点击文件名），点击进入查看视图。
  - **CODE 类**：打开文件浏览视图，左侧为按 `files[].path` 构建的可折叠目录树（目录/文件层级清晰，支持长路径、移动端可收起/切换），右侧为选中文件内容区，显示路径、语言、大小、行数等信息，使用 `LazyCodeBlock`（支持语言高亮，不支持的语言降级 `<pre>`）展示代码；加载中、空内容、截断提示、加载失败均有明确状态；文件列表项点击/「查看」按钮可直接定位到对应文件。
  - **DOCUMENT 类**：点击文档的「查看」打开内容预览（弹窗内或详情内面板），展示提取后的文本内容，超长内容区域内部滚动并受视口高度限制；`FAILED` 文档展示其错误信息；同样保持弹窗不超出视口、可关闭返回详情。
  - 查看文件不影响详情中现有基本信息 / 统计 / 任务展示；关闭查看视图后仍停留在详情弹窗。

### 6. 多知识库页面布局优化
- 结合第 2 点（检索卡片移入弹窗），重新组织知识库页：页头（标题 + 操作按钮，含「检索测试」）→ 列表头（总数 + 可选筛选/排序不强制）→ 卡片网格。
- 卡片紧凑化、信息层次一致：
  - 头部：名称（超长省略 + tooltip/换行策略稳定）与类型/状态标签对齐；描述最多两行。
  - 统计：4 项统计保持一行 4 列，移动端 2 列；索引模式与 Embedding 信息压缩为紧凑的一行/标签（保留 tooltip），避免大块 meta 占高。
  - 最近任务：压缩为紧凑样式（状态标签 + 进度条 + 处理数量 + 截断的消息/错误），不再撑出大面积留白。
  - 错误信息：展示但限制长度，不破坏卡片高度与操作区。
  - 操作区：固定位于卡片底部、按钮换行规则清晰（桌面尽量一行，移动端自动换行），更新时间与操作不重叠；`PROCESSING` / `EMPTY` 禁用规则保持不变。
  - 卡片等高、间距一致；桌面 1–3 列自适应（如 `minmax(340px, 1fr)`）、平板 2 列、手机 1 列；大量知识库时滚动流畅、无横向溢出。
- 中英文 i18n（`knowledge.json` / `ai.json` 的 `zh-CN` 与 `en-US`）同步新增文案。

## Acceptance Criteria

- [ ] AI 配置弹窗点击「获取模型」后，模型列表以 Popover 形式浮出，不改变表单高度；搜索、选择回填、关闭行为正常；对话 / Embedding 两个 Tab 均生效。
- [ ] 知识库页无检索常驻卡片；页头「检索测试」打开弹窗；弹窗在 1366×768 与手机宽度下不超出视口，结果区域内部滚动，控件区始终可见。
- [ ] 上传/重建索引成功后，`knowledge_bases.error_message` 与已恢复文档的 `knowledge_documents.error_message` 为 `NULL`（数据库层面真正清空）；已有错误在任务处理中/成功后不再残留于卡片与详情。
- [ ] 上传弹窗在桌面与手机视口下按钮始终可见，不被 toast/提示遮挡；校验错误在弹窗内联展示；成功后弹窗关闭并提示成功。
- [ ] CODE 知识库详情可打开文件浏览：左侧目录树 + 右侧代码内容，点击文件加载正确内容，非法路径/二进制/超大文件有合理处理与提示。
- [ ] DOCUMENT 知识库详情可查看文档提取内容（按分块顺序拼接），失败文档显示错误信息。
- [ ] 多个知识库（含长名称/长描述/报错/处理中/不同状态混合）时页面网格整齐、卡片等高、操作区不溢出、移动端单列正常。
- [ ] 后端新增单测覆盖：错误信息清空逻辑、文件内容读取（所有权、路径穿越、类型校验、截断/二进制拒绝）、文档内容聚合；`mvn test` 通过。
- [ ] 前端 `npm run lint`、`npm run build` 通过；i18n 中英文 key 完整。

## Definition of Done

- 后端新增/修改代码带单测，全量 `mvn test` 通过。
- 前端 lint、typecheck（build）通过；i18n 双语同步。
- 相关 spec（`.trellis/spec/backend/knowledge-base-rag.md`、frontend 约定）如有新约定则更新。
- 不修改与本任务无关的 `docker/mineru/Dockerfile` 既有本地改动。

## Technical Approach

- **前端**：
  - `AiResumeAssistant.tsx`：新增可复用 `ModelPickerPopover`/改造 `ModelList` 为 `Popover` 内容，受控 `open` 状态；保留 `handleFetchModels` / `handleFetchEmbeddingModels`。
  - 新增 `KnowledgeSearchModal.tsx`（或改造 `KnowledgeSearchPanel` 支持 modal 模式），`KnowledgeBasePage` 增加检索入口按钮与 modal 状态；CSS 增加弹窗内滚动布局。
  - `KnowledgeUploadModal.tsx`：按钮移入 `ResponsiveModal` `footer`，错误内联化，成功先 `onClose` 再提示；body 限高滚动。
  - 新增 `KnowledgeFileBrowserModal.tsx`（左目录树 + 右内容）与 `KnowledgeDocumentPreviewModal.tsx`（或合并为 `KnowledgeFileViewerModal`）；`KnowledgeBaseDetailModal` 增加查看入口与状态；`knowledgeApi.ts` 增加 `getKnowledgeFileContent`、`getKnowledgeDocumentContent`；`types.ts` 增加响应类型。
  - `KnowledgeBaseCard.tsx` + `index.css` 重构卡片与网格。
- **后端**：
  - `KnowledgeBaseService.updateStatus()` 修复 null 清除：对 `error_message` 使用显式置空更新（MyBatis-Flex `UpdateChain` 或 `update(entity, false)` 仅针对可控字段），并调整 `KnowledgeIngestionService.indexDocuments()` 文档级错误清除。
  - 新增 `KnowledgeContentService`（或并入 `KnowledgeBaseService`）负责读取仓库文件与聚合文档分块，新增 DTO 与 Controller 端点；复用 `KnowledgeStorage.resolveUnder` 做安全校验；请求大小/截断常量与错误码。
  - 单测：`KnowledgeBaseServiceTest` / `KnowledgeIngestionService` 相关验证（Mockito）+ `KnowledgeContentServiceTest`（临时目录真实文件 + mock mapper）。
- **数据库**：无需新增迁移，仅修正既有 `error_message` 清空行为。

## 实施结果（2026-12-17）

- **后端**：`KnowledgeBaseService.updateStatus()` / `KnowledgeIngestionService.indexDocuments()` 改用 `update(entity, false)` 让 null 字段真正落库，空 errors 归一化为 `null`；新增 `KnowledgeContentService` + `GET /{id}/files/content`、`GET /{id}/documents/{documentId}/content` 与对应 DTO/错误码（`codeKbViewRequired`、`documentKbViewRequired`、`fileNotFound`、`fileNotViewable`、`documentNotFound`）。
- **后端测试**：新增 `KnowledgeContentServiceTest`、`KnowledgeBaseServiceTest`、`KnowledgeIngestionServiceReindexTest`；`mvn test` 全量通过（JDK 21）。
- **前端**：AI 模型列表改为 Popover（搜索/滚动/选择回填/关闭，不挤压表单）；检索测试改为 `KnowledgeSearchModal`（视口内固定高度、结果区域内部滚动、错误内联）；上传弹窗按钮移入固定 footer、错误内联、成功先关闭弹窗、说明合并、文件列表限高滚动；详情新增代码文件浏览器（左目录树 + 右 `LazyCodeBlock` 内容，含截断/二进制/缺失/加载态）与文档提取内容预览；卡片紧凑化 + 新网格布局；中英文 i18n 同步。
- **前端检查**：`npm run lint`、`npm run build` 通过。
- **Spec 更新**：`knowledge-base-rag.md`（新增接口、错误矩阵、MyBatis-Flex null 更新陷阱、测试项）与 `frontend/component-guidelines.md`（弹窗内部滚动/固定 footer/Popover 选择器约定）。

## Decision (ADR-lite，2026-12-17 用户确认)

- **文档查看**：采用「提取文本预览」——只展示按 chunk 顺序聚合的已入库文本，不提供原文件下载/内嵌预览，不触发 MinerU 重新解析。
- **多库布局**：采用「紧凑卡片网格」——压缩卡片高度与信息密度、统一底部操作区，桌面自适应 1–3 列，不做列表/表格或主从布局。
- **范围**：按本 PRD 全部 6 项开始实现。

## Out of Scope

- 不新增文档在线渲染（Office/PDF 原文件内嵌预览）与下载 UI；文档仅查看已提取文本内容。
- 不做文件编辑、上传覆盖删除单文件、目录搜索/全文高亮等进阶文件浏览器能力。
- 不改动 RAG 检索算法、Embedding/MinerU 配置与部署脚本。
- 不重构 AI 配置整体弹窗结构与其他页面。

## Technical Notes

- 关键文件：
  - 前端：`frontend/src/features/ai/components/AiResumeAssistant.tsx`（`AiConfigurationModal` / `ModelList`）、`frontend/src/features/knowledge/components/{KnowledgeSearchPanel,KnowledgeUploadModal,KnowledgeBaseDetailModal,KnowledgeBaseCard,KnowledgeCreateModal}.tsx`、`frontend/src/pages/KnowledgeBasePage.tsx`、`frontend/src/features/knowledge/{api/knowledgeApi.ts,types.ts,constants.ts,utils.ts}`、`frontend/src/components/shared/ResponsiveModal.tsx`、`frontend/src/index.css`。
  - 后端：`backend/src/main/java/com/smartresume/knowledge/{controller/KnowledgeController.java, service/KnowledgeBaseService.java, service/KnowledgeIngestionService.java, service/KnowledgeStorage.java, dto/KnowledgeDtos.java, service/KnowledgeUploadService.java}`。
  - i18n：`frontend/src/i18n/locales/{zh-CN,en-US}/{knowledge,ai}.json`。
- MyBatis-Flex 1.11.8 中 `BaseMapper.update(entity)` 默认忽略 null 字段；清空字段需显式更新或使用不忽略 null 的重载/UpdateChain。
- 文件读取限制建议：仓库文件查看上限 512KB（超出截断并标记），文档内容按 chunk 顺序拼接，避免一次性读取超大文本；接口返回 JSON，不直接暴露文件系统路径以外信息。
- 遵循 `.trellis/spec/frontend/*`（组件约定、type-safety）与 `.trellis/spec/backend/knowledge-base-rag.md`（知识库契约、权限隔离、错误码）。
