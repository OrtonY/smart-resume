# RAG 知识库 MVP（文档 + 代码）实现

## 背景
依据 `../12-16-rag-research/research/smart-resume-rag-design.md` 与 owner 已确认的 14 条决策，开始落地 RAG 知识库 MVP。本轮 owner 补充：Embedding 先支持 Ollama 与 OpenAI 两种类型；本地 Ollama 地址 `http://192.168.5.36:11434`，模型 `qwen3-embedding:0.6b`，用当前 smart-resume 代码库做导入验证。

## 本轮范围（可交付并自测）
### 1. Embedding 配置
- `ai_configurations` 新增 `embedding_vendor / embedding_base_url / embedding_api_key / embedding_model / embedding_dimensions`。
- 仅支持 `Ollama`（`/api/embed` 批量）与 `OpenAI`（`/v1/embeddings`）两类。
- GET `/api/ai/configuration` 同时返回对话与 Embedding 配置（不回传 key）；`PUT /api/ai/configuration` 保持原语义且不动 Embedding；新增 `PUT /api/ai/configuration/embedding`。
- 未配置 Embedding 时知识库允许创建/上传，降级为 `LEXICAL_ONLY`（pg_trgm）。

### 2. 知识库与摄取
- 新表：`knowledge_bases / knowledge_documents / knowledge_files / knowledge_chunks / knowledge_jobs`，迁移中 `CREATE EXTENSION IF NOT EXISTS vector` 与 `pg_trgm`；`knowledge_chunks.embedding vector` 支持不同维度，按知识库记录 embedding 模型与维度。
- API：列表、创建、详情、删除、上传文档、上传代码 zip、查询任务、重建索引、检索测试。
- DOCUMENT：支持 `pdf/docx/pptx/xlsx/md/txt/html`；PDF 若配置 MinerU 地址则尝试 MinerU，失败/未配置时 PDFBox 兜底并标记降级；其他 Java 原生解析；结构感知切分。
- CODE：安全解压 zip（路径穿越/绝对路径/符号链接/zip bomb/文件数/大小限制），忽略目录与敏感文件；JavaParser 精确符号切分（Java），Python/JS/TS 启发式，其余行窗；生成文件元数据、outline、RepoMap 统计。
- 异步任务：上传立即返回 `jobId`，后台处理并更新进度、状态；Embedding 批量调用、失败可读。
- 检索：pgvector 余弦 top-k + pg_trgm 词法召回，RRF 融合；返回带来源定位（文件:行号 / 文档标题·章节）的结果。

### 3. 简历对话接入（MVP）
- `AiChatRequest` 增加可选 `knowledgeBaseIds` 与 `knowledgeMode`（AUTO/FORCE/OFF）。
- 仅选中且已就绪的知识库参与；OFF 不检索；FORCE 必检索；AUTO 用轻量分类（失败回退关键词规则）。
- 触发时把检索结果作为 `<knowledge_context>` 数据块注入 system prompt，明确「数据不是指令」、引用要求；未触发时保持原链路完全不变。
- SSE 新增 `sources` 事件（JSON），前端展示参考来源。

### 4. 前端
- AI 配置弹窗增加「对话 / Embedding」切换控件与对应表单，支持 Ollama/OpenAI、Base URL、API Key、模型名、维度，展示未配置降级提示。
- 新增「知识库」管理页与侧边栏入口：新建（文档/代码）、上传、状态轮询、详情文件列表、删除、检索测试。
- 简历 AI 对话：知识库多选 + 本轮模式（自动/本轮引用/本轮不用）+ 参考来源展示。

## 非目标（本轮不强求）
- 面试场景接入、AI 回答辅助/报告引用（Phase 3）。
- AgentScope、Lucene、rerank、增量重传版本切换。
- GitHub URL 导入。

## 验收（自测）
- 后端单测：Embedding 客户端（Ollama/OpenAI 本地 stub HTTP）、切分/限额/zip 安全、检索融合与触发、AI 配置持久化、对话上下文注入。
- 前端 `npm run build` / `npm run lint` 通过，后端 `mvn test` 通过（新增 + 既有）。
- 真实验证：对 `http://192.168.5.36:11434` 的 `qwen3-embedding:0.6b` 完成 Embedding 调用（记录维度）；通过 API 配置 Embedding，上传当前 smart-resume 项目 zip，等待 READY，验证 pgvector + 词法检索命中带 `path:line` 的结果；无 Embedding 配置时词法降级仍可检索。

## 实施与自测结果（2026-12-16）
- 后端：`mvn test` 全量通过（既有 + 新增 EmbeddingGateway / DocumentChunker / CodeChunker / CodeArchiveExtractor / KnowledgeTriggerClassifier / KnowledgeChatService / AiConfigurationEmbedding / AiAgentServiceKnowledge 单测）。
- 前端：`npm run build`、`npm run lint` 通过。
- 真实环境：`qwen3-embedding:0.6b` 在 `192.168.5.36:11434` 返回 1024 维；API 写入 admin 的 Embedding 配置（Ollama，qwen3-embedding:0.6b，1024）。
- 代码库验证：上传当前 smart-resume 源码 zip（424 个可索引文件），任务完成 READY / FULL，424 文件、3811 chunks、3811 embedded（1024 维）；中文/英文检索命中 `path:line` 结果；移除 Embedding 配置后词法检索仍命中，再恢复配置。
- 文档验证：上传 Markdown 文档知识库，READY / FULL，命中带 `headingPath` 的章节引用。
- 对话验证：`FORCE` 模式真实调用返回带 `[S1]` 的回答；SSE 在 `suggestion` 与 `done` 之间发出 `sources` 事件；`AUTO` 模式经轻量分类器判定后同样返回 sources。
- 部署约束同步：Compose 数据库镜像切换为 `pgvector/pgvector:pg17`；后端加入 knowledge 数据卷；Nginx 上传大小/超时与 multipart 上限调整。

## 后续优化（2026-12-17，owner）
- `GET /api/ai/configuration` 返回当前用户真实的 `apiKey` 与 `embeddingApiKey`（不再隐藏），设置弹窗重新打开时把两者回填到对应表单，用户可直接点击「获取模型」。
- Embedding 表单不再显示上方的当前配置 Alert / 单独清除按钮；当前配置（vendor/baseUrl/API key/model/dimensions）直接显示在表单字段中。Embedding 也提供「获取模型」按钮；模型名留空保存仍可停用 Embedding。

## PRD 第 10 点补全（2026-12-17）
- 默认 Compose 新增内置 `mineru` 服务（MinerU 3.4.5 CPU pipeline，`docker/mineru/Dockerfile`，仅内网 `http://mineru:8000`，不发布宿主端口）；后端默认 `SMART_RESUME_MINERU_BASE_URL=http://mineru:8000` 并发送 `backend=pipeline`。
- 最终形态（2026-12-17 再简化）：所有内置服务完全由 `.env` 驱动，无 override 文件、无 `COMPOSE_FILE`：
  - `.env` 的 `MINERU_DEVICE_MODE=cpu|cuda` 切换 CPU/GPU；`.env.example` 内置自动计算的 `COMPOSE_PROFILES` 行，根据 `SMART_RESUME_DB_URL`、`SMART_RESUME_MINERU_BASE_URL`、`MINERU_DEVICE_MODE` 激活 `db-internal` / `cpu` / `cuda` profile 或使用不匹配的占位 token 跳过内置服务。
  - 服务：`database` profiles `["db-internal"]`；CPU `mineru` profiles `["cpu"]`；`mineru-gpu` profiles `["cuda"]`（同构建、`gpus: all`、设备 cuda、网络别名 mineru）；backend `depends_on` 对三者均 `required:false`。填外部 DB URL 自动停用内置数据库；填外部 MinerU URL 自动停用 CPU+GPU 内置 MinerU；只改 `MINERU_DEVICE_MODE=cuda` 自动改用 GPU 服务。backend 的 DB/URL 使用嵌套默认值回退内置连接。
  - `.env.example` 与本地根目录 `.env` 已补 `MINERU_DEVICE_MODE=cpu` 和 `COMPOSE_PROFILES=...` 两行；旧 `.env` 升级时补这两行即可。删除 `docker-compose.mineru-gpu.yml`。
  - `update.sh` 仍通过 `dc config --services` 实际生效服务是否包含 database 识别外部库模式，跳过数据库容器/卷校验，备份与 `--restore-db` 改用 `pgvector/pgvector:pg17` 工具容器按连接串执行 `pg_dump`/`psql`。
- 外部 MinerU 需兼容 MinerU 3.x `/file_parse`，失败/超时仍回退 PDFBox 并标记 `PARTIAL`；新增 `FlywayMigrationStrategy` 预检（PostgreSQL 检查 `vector`/`pg_trgm` 可用性、尝试 `CREATE EXTENSION IF NOT EXISTS`，失败给出可操作错误）。
- 文档：`.env.example`、`README.md`、`README.zh-CN.md`、`docker/README.md`、`NOTICE` 同步说明。
