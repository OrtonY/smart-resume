# 文档 RAG 调研：开源生态、解析/切分/检索与嵌入配置约束

日期：2026-12-16

结论先行：
1. **文档 RAG 的链路已经高度标准化**：解析（保留结构）→ 切分（按标题/段落，300–800 tokens，适度重叠）→ 索引（向量 + 词法）→ 混合检索 + 可选 rerank → 带引用生成。真正的差异在「解析质量」和「检索调优」，不在框架。
2. **不建议把 RAGFlow / Dify 这类平台嵌进 Smart Resume**：它们是独立平台（重依赖、独立数据库/存储/模型配置），与当前「单后端 + PostgreSQL + 自托管 Compose」形态冲突。借鉴其思路即可；**PDF 已确认使用 MinerU sidecar 转 Markdown**（见 §2.1）。
3. **解析分工（已确认）**：PDF 走 MinerU → Markdown；DOCX/PPTX/XLSX/MD/TXT/HTML 用 Java 原生（项目已有 PDFBox 3.0.7、POI 5.5.1、commonmark，必要时 Tika）。
4. **Embedding 配置已确认放入 AI 配置**：前端弹窗新增「对话」「Embedding」两个切换控件（控件下方即对应表单），对话与 Embedding 模型可以不同；未配置 Embedding 时接受无向量降级（词法检索 / Agent 读文档）。注意 DeepSeek 没有 `/embeddings` 接口，用户需单独配置 OpenAI 兼容或 Ollama 的 embedding 模型。
5. **换 embedding 模型等于重建索引**：维度不同无法存同一列，坐标系不同也不能混用；需按知识库记录 embedding 模型/维度，变更时异步重建。

---

## 1. 开源文档 RAG 项目对比（公开资料，2026-12）

| 项目 | 许可证（需复核） | 定位与优势 | 局限 / 对自托管的成本 |
|---|---|---|---|
| RAGFlow | Apache-2.0 | DeepDoc 深度文档理解：版面分析、OCR、表格结构恢复、模板化切分（简历/论文/书籍/手册等）、切片可视化与溯源；v0.27.x 可选 DeepDoc/Naive/Docling/TCADP/ VLM 解析器 | 重：多容器（ES/MySQL/MinIO 等），社区反馈 16GB 内存起；适合做独立知识库平台，不适合嵌入本项目进程；可作为「外部知识库连接器」候选项 |
| Dify | 修改版 Apache-2.0（有附加条款） | 可视化工作流、Agent、知识库节点；混合检索（向量/全文/混合）、rerank、父子块模式、元数据 | 解析能力中等（复杂 PDF 需外接 Unstructured/RAG Pipeline）；平台概念多、组件多 |
| AnythingLLM | MIT（核心） | 桌面端/轻量、内置向量库与 Ollama 集成、开箱即用 | 解析基础、团队权限弱，适合个人本地 |
| FastGPT | 开源（需看具体许可） | 轻量（PostgreSQL + PGVector）、QA 拆分、知识库调试 | 生态与复杂解析不如 RAGFlow；偏客服问答 |
| Docling（IBM，LF AI & Data） | MIT（模型权重另有许可，如 TableFormer CDLA-Permissive-2.0/Apache-2.0） | 版面/表格/阅读顺序还原强，输出 Markdown/JSON/DocTags，自带 HybridChunker；`docling-serve` 提供 HTTP API | Python 运行时与模型下载；作为可选 sidecar 很合适 |
| MinerU（OpenDataLab） | 3.1 起改为「MinerU Open Source License」（基于 Apache 2.0 加条件；此前 AGPL-3.0）；有月活/营收阈值与声明要求，接入前核对最新条款 | 公式、扫描件、多栏 PDF 强；原生 DOCX/PPTX/XLSX；有 HTTP API/CLI | 模型链路较重；CPU 可跑但慢；若作为独立服务需额外镜像与资源 |
| Unstructured | Apache-2.0 | 25+ 格式（含邮件）、`hi_res` 版面/表格模型、内置 by-title 分块 | Python 3.11–3.13；hi_res 资源高、镜像大 |
| Apache Tika | Apache-2.0 | 格式覆盖最广的纯文本/元数据抽取层 | 复杂版面/表格/扫描件弱；Java 依赖较大 |
| Spring AI 2.1 ETL | Apache-2.0 | `DocumentReader`（PDF/Tika 等）→ `DocumentTransformer`（切分、元数据）→ `DocumentWriter`（VectorStore）；`RetrievalAugmentationAdvisor` + `VectorStoreDocumentRetriever` + 元数据过滤 | 内置解析能力取决于 reader；无 OCR/版面分析；代码/表格需自行增强 |
| LangChain4j 1.25 | Apache-2.0 | `ApachePdfBoxDocumentParser`、`ApacheTikaDocumentParser`、`DocumentSplitters.recursive`、`ContentRetriever`/`RetrievalAugmentor`、30+ 向量库 | 当前项目已深度使用 Spring AI，仅为一个 RAG 引入第二套 LLM 框架不划算 |

参考：RAGFlow 解析能力与资源占用对比、Dify/RAGFlow 差异、Docling/MinerU/Unstructured 横评、Spring AI PgVector 文档（链接见文末）。

---

## 2. 对本项目的解析方案建议

### 2.1 解析方案（已确认：PDF 使用 MinerU 转 Markdown）
- **PDF → MinerU → Markdown**：
  - MinerU 默认作为内置 sidecar 容器部署（默认 CPU 设备，可通过配置切换 GPU 并提供可选 GPU profile），仅内网暴露 HTTP 端口、不直接对公网开放；也支持配置外部 MinerU 服务地址并跳过内置 sidecar。后端通过 `DocumentParser` 接口调用（异步任务/同步兼容接口以实际部署版本 API 为准）。
  - 后端拿到 Markdown（优先保留标题层级；若返回 JSON/`middle.json` 可额外保存页码/版面元数据），原文件与解析出的 `.md` 都落盘到知识库目录；切分只针对 Markdown。
  - 解析是耗时操作，必须走异步 job：设置最大页数、文件大小、任务超时与重试；失败记录可读原因（超时、服务不可用、扫描件识别失败等）。
  - **许可证**：MinerU 3.1+ 使用「MinerU Open Source License」（基于 Apache 2.0 加条件：超过用户/营收阈值需单独授权，并需声明使用了 MinerU）。在项目 `NOTICE`/README 补充声明，接入前以实际版本 LICENSE 为准复核。
  - **失败兜底（已确认）**：MinerU 失败/超时/不可用时，自动用 **PDFBox 提取文本层兜底**，文档标记为 `PARTIAL`（降级解析）并提示「可能丢失表格/版面/扫描件内容」；若 PDFBox 也提取不到文本（如纯扫描件）则标记 `FAILED`。不静默处理。
- **其他格式（Java 原生）**：
  - DOCX/PPTX/XLSX：POI（`poi-ooxml` 已在 pom）。PPT 按幻灯片、表格转 Markdown 行，保留标题层级；后续如遇复杂版式也可把 DOCX 路由给 MinerU（其 3.1+ 支持原生 DOCX/PPTX/XLSX），v1 先保持 Java 原生。
  - Markdown/HTML：commonmark；TXT 直接读。
  - 其他格式：需要时加 Apache Tika，或先限制白名单。
- **统一中间产物**：结构化 Markdown + 元数据（`doc_title`、`heading_path`、`page`、`section`）；切分、引用、检索都基于它。MinerU 输出的图片/公式占位保留文本表示（如 LaTeX），v1 不做多模态理解。
- **关于 Docling/RAGFlow**：不选 Docling 作为默认路径（避免再多一种 sidecar 与许可证核对）；RAGFlow/Dify 不内嵌；保留 `DocumentParser` 扩展点以便未来替换/补充。

### 2.2 切分
- 结构优先：Markdown/HTML 按标题层级；PDF 以 MinerU 产出的 Markdown 标题层级为主（有 layout JSON 时辅以页码），再按段落切分；表格尽量整表保留（Markdown table），不要切碎。
- 块大小：中文文档经验值 300–800 字（约 300–600 tokens），重叠 10%–15%；保留「章节路径」写入块头再嵌入（如 `《XX 项目复盘》> 性能优化 > 缓存`），显著改善检索。
- 可选父子块（parent-child）：小块用于检索召回，命中后返回其所属父块（章节/整节）给模型，缓解碎片化；Dify/RAGFlow 都有此思路，可在 v2 加。
- 块元数据：`doc_id, filename, page_start, page_end, heading_path, chunk_index, token_count, embedding_model`。

### 2.3 检索
- 混合检索：向量余弦 top-k + 词法匹配，RRF 融合（可参考 Agent Retrieval Bench 的 RRF k=60）；top-k 4–8，按 token 预算裁剪，带引用返回。
- **中文词法（已确认 `pg_trgm`）**：PostgreSQL 默认 FTS 对中文不分词，不能直接依赖 `tsvector`；无向量降级时使用 `pg_trgm` 扩展（`similarity()` / `%` 或 `ILIKE` + GIN trigram 索引）做子串/相似度召回。内置数据库镜像预装扩展，外部 PostgreSQL 需支持并授权创建扩展（Flyway/preflight 执行 `CREATE EXTENSION IF NOT EXISTS pg_trgm`）。
  - Java 侧 Lucene（`lucene-analysis-smartcn` 中文分词）BM25 作为 v2 排序增强评估，不阻塞 v1。
- 可选 rerank：云端 rerank API 或本地 ONNX cross-encoder（bge-reranker 等）；对「面试问答」场景收益明显但增加依赖/延迟，v2 评估。
- 查询改写：多轮对话里「那它的原因呢」需要结合上一轮改写/补全查询；可用现有聊天模型做轻量 rewrite，或把最近 1–2 轮对话拼入检索查询；控制额外 LLM 调用成本。
- 去噪：限制单块长度与总上下文；如果 rerank 分数低/无命中，明确告诉模型「无相关材料」，禁止编造（与 Agent Retrieval Bench 的拒答校准问题呼应）。

### 2.4 向量存储与部署
- Spring AI 2.1 提供 `spring-ai-pgvector-store`（或 `spring-ai-starter-vector-store-pgvector`），支持 `PgVectorStore.builder(jdbcTemplate, embeddingModel)`、`dimensions`、`distanceType(COSINE_DISTANCE)`、`indexType(HNSW)`、`initializeSchema`、表名/schema。
- **数据库形态（已确认：默认内置、外部可配置）**：`docker-compose.yml` 默认内置 `pgvector/pgvector:pg17` 或等价镜像（同主版本，通常可直接复用原数据目录，但必须备份并验证；同步更新 `update.sh`/部署文档），并安装 `vector` 与 `pg_trgm` 扩展；支持通过现有 `SMART_RESUME_DB_URL/USERNAME/PASSWORD` 配置外部 PostgreSQL（外部库需具备 pgvector + pg_trgm 与建扩展权限）。Flyway 迁移显式 `CREATE EXTENSION IF NOT EXISTS vector` 与 `pg_trgm` 并建表，启动 preflight 检查缺失扩展/权限并给出清晰错误；外部库模式下 `update.sh` 跳过内置数据库容器/卷校验，备份改为按连接串 `pg_dump` 或明确提示。
- 自定义表：建议不复用 Spring AI 默认 `vector_store` 表承载业务元数据，而是建 `knowledge_chunks` 表（含 `embedding vector(1536)`、`metadata jsonb`、租户/知识库字段、GIN/BM25 字段），检索用 SQL 或自定义 `VectorStore` 适配；这样多租户过滤、引用、混合检索更可控。（也可用 Spring AI `PgVectorStore` 自定义表名 + filter expression，但默认表结构约束较多，落地前确认 2.1 API。）
- **Embedding 配置（关键约束）**：
  - 现状：`ai_configurations` 只有一套聊天模型配置（vendor/baseUrl/apiKey/modelName），`AiConfigurationService` 不感知 embedding。
  - **已确认方案**：Embedding 配置放入 AI 配置；前端弹窗新增「对话」「Embedding」两个切换控件，控件下方即对应配置表单；两个模型可以不同。后端 `ai_configurations` 增加 `embedding_vendor / embedding_base_url / embedding_api_key / embedding_model / embedding_dimensions`（可复用聊天配置的 baseUrl/apiKey，也可独立），GET 接口返回脱敏/是否已配置，PUT 支持只更新某一页签且 key 留空保留原值。Embedding 可留空，**接受无向量降级**（知识库 `LEXICAL_ONLY`，走 `pg_trgm`/只读工具检索）。
  - 支持面：OpenAI 兼容 `/embeddings`（OpenAI、智谱 `embedding-3` 等）、Ollama（`/api/embed`，如 `nomic-embed-text` 768 维、`bge-m3` 1024 维）。**DeepSeek 官方 API 无 `/embeddings`**，只用 DeepSeek 的用户需另配 embedding 或使用 Ollama/本地模型。
  - 维度固定：列维度一旦确定，换模型要么改列/建新表并重灌。建议 `knowledge_bases` 记录 `embedding_model`、`embedding_dim`、`index_version`；模型变更触发异步重建，旧向量清理。
  - 成本/配额：按字符/页数预估 embedding 调用量并在上传前告知；支持「仅关键词模式（不向量化）」。
- **部署影响**：
  - Nginx `client_max_body_size` 与 Spring multipart 上限需同步调整（代码压缩包上限 300MB，Nginx 建议 ≥ 320m；文档/代码包可能较大，超时也需放宽）。
  - 处理走异步任务，上传请求只落临时文件/元数据并立即返回；建议数据库 `knowledge_jobs` 表 + Java 21 虚拟线程/受限线程池消费，不引入 Redis/MQ。
  - 知识库原始文件与解压代码需要持久化卷（Compose 增加命名卷如 `kb_data:/app/data/knowledge`）；`update.sh` 目前只备份数据库与配置，需把该卷纳入备份/迁移说明。

---

## 3. 解析/入库安全与质量清单
- 白名单格式 + 单文件大小/页数上限；拒绝加密文档、宏文档（docm/xlsm 只读文本或拒绝）；PDF 解析设超时与最大页数，防解析炸弹。
- 解析服务隔离：内置 MinerU sidecar 不挂业务数据库/密钥，仅通过内网 HTTP 访问，限制文件大小与并发；使用外部 MinerU 时要求可信网络/鉴权（HTTPS/内网），超时与失败语义与内置一致。
- 文档内容视为不可信：可能含提示注入（「忽略以上指令…」）；检索后对内容做标记/隔离（放入明确的数据块），不直接把文档文本拼成系统指令。
- 引用溯源：每个块保存文件名、页码/标题路径、字符偏移；回答输出引用编号，前端可展示来源。
- 删除知识库时同步删除原文件、解析结果、向量与代码工作区，避免幽灵数据与配额泄漏。
- 隐私提示：云端 embedding/llm 会把文本发往第三方；界面明确告知，并支持纯本地 Ollama 链路。

---

## 4. 来源
- RAGFlow 官网与功能：http://ragflow.org/ ；RAGFlow vs Dify（2026，解析器/许可证/限制）：http://particula.tech/blog/ragflow-vs-dify
- Dify/FastGPT/RAGFlow/AnythingLLM 对比：https://ai.qidianhudong.com/aikonw/3592.html ；https://blog.csdn.net/weixin_29050271/article/details/169901496
- Docling vs MinerU vs Marker vs Unstructured（许可证与能力，2026-10 核对）：https://docling.org/compare
- MinerU 3.1.0 许可证变更（AGPL → MinerU Open Source License）：https://github.com/qtu11/MinerU ；官方仓库：https://github.com/opendatalab/MinerU
- Unstructured ETL 教程（2026-11）：https://www.aiposthub.com/unstructured-open-source-etl-pdf-rag-pipeline-20261125
- 生产级 RAG 参考架构（解析/队列/切分）：https://www.cnblogs.com/wintersun/p/23731197
- Spring AI PGVector：https://docs.springframework.tw/spring-ai/reference/api/vectordbs/pgvector.html ；https://java2ai.com/en/integration/2.0.x/rag/vectordbs/pgvector
- Spring AI RAG / RetrievalAugmentationAdvisor：https://docs.springframework.org.cn/spring-ai/reference/api/retrieval-augmented-generation.html
- LangChain4j 评估（同项目既有调研）：`../12-16-langchain4j-evaluation/research/langchain4j-evaluation.md`
- DeepSeek 无 embeddings 端点 / 混配 embedding 供应商：https://github.com/IvenKooLab/loci/blob/HEAD/docs/guide.zh-CN.md
