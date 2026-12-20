# 向量知识库最佳实践调研与 RAG 优化

## Goal

基于 `research/vector-kb-best-practices.md` 的调研结论，把 Smart Resume 现有知识库从「能用的混合检索 MVP」升级为更稳、更快、可回归的向量知识库：让向量检索真正命中 ANN 索引、过滤条件下召回不塌方、top-k 不被低相关/重复内容污染，修复切分缺陷，并让代码库重建索引只重嵌变化的文件。

## Requirements

1. **向量索引迁移（V32）**
   - 新增 Flyway `V32__knowledge_vector_indexes.sql`：为 `knowledge_chunks.embedding` 这个无维度 `vector` 列按常见维度创建 HNSW 部分表达式索引：
     - 384 / 768 / 1024 / 1536 维：`((embedding::vector(N)) vector_cosine_ops) WHERE vector_dims(embedding) = N`
     - 3072 维：`((embedding::halfvec(3072)) halfvec_cosine_ops) WHERE vector_dims(embedding) = 3072`
   - 使用 `CREATE INDEX IF NOT EXISTS`，不破坏已有 V31 数据；其他维度不建索引但功能保持（顺序扫描）。
2. **向量查询命中索引 + 过滤 ANN 调优**
   - `KnowledgeRetrievalService.vectorSearch` 根据查询向量维度，对已建索引的维度使用与索引完全一致的 cast 表达式（`embedding::vector(N)` / `embedding::halfvec(N)`），并附加 `vector_dims(c.embedding) = N` 谓词；其余维度保持 `embedding` 原始写法。
   - 在独立事务中执行向量查询：探测当前数据库是否支持 `hnsw.ef_search` / `hnsw.iterative_scan`（`current_setting(..., true)` 非空，缓存结果）；支持则 `SET LOCAL hnsw.ef_search = <配置值>`，支持 `iterative_scan` 时追加 `SET LOCAL hnsw.iterative_scan = relaxed_order`。旧版 pgvector 或探测失败时跳过设置，不阻断查询；向量查询整体异常仍回退词法检索。
   - `KnowledgeProperties` 增加 `minVectorSimilarity`（默认 0.2）、`maxHitsPerSource`（默认 3）、`vectorEfSearch`（默认 80），并在 `application.yml` 提供 `SMART_RESUME_KNOWLEDGE_*` 环境变量默认值。
3. **检索质量控制**
   - 向量候选按 `minVectorSimilarity` 过滤（过滤 NaN/Inf），全部低于阈值时 `vectorAttempted=false`、词法权重恢复 1.0。
   - 词法查询对“完整查询短语精确命中”加权（`+0.25`，LIKE 通配符转义），不改变现有 OR 匹配与候选上限。
   - RRF 融合后执行：规范化内容去重（保留排名更高者）、单来源（`sourceRef`）最多 `maxHitsPerSource` 条；若因上限不足 `topK`，按原排名回填剩余非重复候选。
   - 融合/去重/多样性逻辑抽为包内纯函数类 `HybridHitRanker`，便于单测。
   - `EmbeddingGateway` 增加 `embedQuery(settings, query)`：按 `(vendor, baseUrl, modelName, dimensions, query)` 做有界 LRU（128 条）缓存，仅成功结果缓存；`KnowledgeRetrievalService` 改用它。
4. **DocumentChunker 改进**
   - 识别 Markdown 围栏代码块（``` / ~~~）：围栏内 `#` 行不作为标题、不更新 `headingPath`；围栏内空行不切块，代码块作为整体保留。
   - 超长块不再固定字符硬切：优先在句末标点/换行/空白边界断开（在 `MAX_CHARS - OVERLAP_CHARS` 窗口内向前寻找最近边界，找不到再硬切），保持块长上限与 100 字符重叠。
   - 保持现有元数据字段（`documentId`/`filename`/`headingPath`）、`sourceType`/`sourceRef` 契约与既有测试期望。
5. **代码库增量重建索引**
   - `KnowledgeIngestionService.reindex` 的 CODE 分支不再先全删 `knowledge_chunks`/`knowledge_files`；改由 `indexRepositoryFiles` 按路径对比现有 `knowledge_files.sha256`：
     - 未变化文件：保留文件记录与块/向量（不再读文件内容/切分/插入）；
     - 变化文件：删除该路径旧块，更新文件记录，重新切分插入（`chunk_index` 从 0 重新编号）；
     - 新增文件：插入记录与块；
     - 已从工作区删除的文件：删除其文件记录与块。
   - 首次上传（`ingestRepository`）仍走同一套逻辑（此时无既有记录，等价全量）。
   - `embedChunks` 在配置了 embedding 时，先把该 KB 中 `embedding_model` 与当前配置不一致（或缺失）的旧向量置空（`embedding=NULL, embedding_model=NULL`），再只嵌入待嵌入块；未配置 embedding 时保留旧向量不动（降级词法）。
   - 进度、`processedFiles`、`RepoOutcome(fileCount,totalBytes,skippedFiles)`、`buildRepoMap` 与既有状态/错误语义保持不变。

## Acceptance Criteria

- [ ] `V32` 迁移文件包含 384/768/1024/1536 的 `vector` 表达式索引与 3072 的 `halfvec` 表达式索引，谓词均为 `vector_dims(embedding) = N`。
- [ ] 单测验证 `KnowledgeRetrievalService` 为 1024 维生成带 `embedding::vector(1024)` 与 `vector_dims(...) = 1024` 的 SQL/参数，非索引维度回退原始 `embedding` 写法（SQL 构造抽为可测方法）。
- [ ] `HybridHitRankerTest` 覆盖：向量/词法 RRF 排序、词法权重切换、内容去重、单来源上限与不足回填、top-k 截断。
- [ ] `DocumentChunkerTest` 新增：围栏内 `#` 注释不改变 `headingPath`；围栏内空行不拆块；超长块在句末断开且块长仍受上限约束；既有测试全部通过。
- [ ] `KnowledgeIngestionServiceReindexTest` 新增代码库增量场景（模拟 mapper 行为或抽纯逻辑验证）：未变文件不重复插入块、变更文件重建、删除文件被清理；换模型时旧向量被清空重嵌（可用 mock 验证 `jdbcTemplate.update` 清理 SQL）。
- [ ] `EmbeddingGatewayTest` 新增查询缓存命中/不同查询不命中测试。
- [ ] 后端 `mvn test` 全量通过（使用 JDK 21）。
- [ ] `.trellis/spec/backend/knowledge-base-rag.md` 同步新契约（索引、检索阈值/多样性、切分、增量重建）。

## Definition of Done

- 代码、迁移、单测完成且全量测试通过；前端无契约变更。
- 规格文档更新完成。
- 按 Trellis Phase 3.4 给出提交计划并经确认后提交。
- 说明未验证项：本机 Docker 守护进程未运行，V32 迁移与真实 pgvector 执行计划未在真实 PostgreSQL 上跑；需在部署环境执行 `EXPLAIN` 复核索引命中（给出命令）。

## Technical Approach

- 不改变表结构与对外 API；新增迁移仅添加部分表达式索引。
- 向量查询继续使用 `JdbcTemplate` + `embedding::vector(N)` 显式 cast 以匹配 HNSW 表达式索引；通过 `TransactionTemplate(PROPAGATION_REQUIRES_NEW)` 包裹 `SET LOCAL` + 查询，确保旧版数据库或语句失败只回滚该段，词法降级不受影响。
- 新增 `HybridHitRanker`（包内类，record `Candidate`/`Ranked`）承载 RRF、去重、多样性与回填；`KnowledgeRetrievalService` 负责 SQL、阈值过滤、metadata 解析与 DTO 映射。
- 查询缓存放在 `EmbeddingGateway`，使用 `LinkedHashMap` accessOrder 有界 LRU + 同步包装；缓存键不含 API key。
- 增量重建在 `KnowledgeIngestionService` 内完成：先从工作区读取全部文件字节并计算哈希（保持既有文件大小/语言/行数行为），再与 `knowledge_files` 现有记录按 path 对比；用 MyBatis-Flex `QueryWrapper` 做删除/更新，保持现有 mapper 风格。

## Decision (ADR-lite)

- **Context**：无维度 `vector` 列无法直接建 HNSW；同时多租户/多模型过滤会让 ANN 召回下降；全量重嵌成本高。
- **Decision**：采用「按维度部分表达式索引 + 查询匹配 cast + 迭代扫描能力探测」；检索侧加阈值/去重/多样性/缓存；切分修复围栏与句边界；代码库按 sha256 增量重建。
- **Consequences**：常见维度（384/768/1024/1536/3072）获得 ANN 索引；其他维度仍顺序扫描但正确。迁移依赖 pgvector 0.7+ 的 `halfvec` 类型（Compose 内置镜像为 0.8.x）；旧外部库在 `iterative_scan` 上自动降级。增量重建需要正确清理已删文件并处理模型切换的向量失效。

## Out of Scope

- cross-encoder rerank、父块/小到大检索、LLM 查询改写、文档库增量重建、向量列改 `halfvec` 存储、评测平台/黄金集管理界面。
- 修改前端 UI 或检索 API 响应字段。
- 修改 Compose/部署脚本（沿用内置 `pgvector/pgvector:pg17`）。

## Technical Notes

- 规格：`.trellis/spec/backend/knowledge-base-rag.md`、`database-guidelines.md`、`quality-guidelines.md`。
- 调研：`research/vector-kb-best-practices.md`。
- 主要文件：`backend/src/main/resources/db/migration/V32__knowledge_vector_indexes.sql`、`KnowledgeProperties.java`、`EmbeddingGateway.java`、`KnowledgeRetrievalService.java`、`HybridHitRanker.java`、`DocumentChunker.java`、`KnowledgeIngestionService.java`、`application.yml` 及对应测试。
- 验证命令（JDK 21）：`JAVA_HOME=<jdk21> backend/mvnw -f backend/pom.xml test`。

## 实施与自测结果（2026-12-20）

- **迁移**：新增 `V32__knowledge_vector_indexes.sql`：384/768/1024/1536 维 `vector` HNSW 部分表达式索引、3072 维 `halfvec` HNSW 部分表达式索引，及 `knowledge_chunks(kb_id, source_ref)` 普通索引。
- **检索**：`KnowledgeRetrievalService` 按查询向量维度拼接与索引一致的 cast 表达式与 `vector_dims` 谓词；在 `REQUIRES_NEW` 事务内 `SET LOCAL hnsw.ef_search`（40..1000 夹取）/ `SET LOCAL hnsw.iterative_scan = relaxed_order`，按 `pg_extension.extversion` 探测能力并缓存；向量候选按 `min-vector-similarity`（0.2）过滤；词法加完整短语 +0.25 加权；新增 `HybridHitRanker` 做 RRF、规范化内容去重、单来源上限（3）与不足回填；`EmbeddingGateway.embedQuery` 增加 128 条 LRU 查询缓存。
- **切分**：`DocumentChunker` 支持 ``` / ~~~ 围栏（不解析其中 `#` 标题、不按空行拆块），超长块按句末标点/换行/空白边界断开（窗口 798 字符 + 100 字符重叠），块长上限保持。
- **增量重建**：`KnowledgeIngestionService.reindex` CODE 分支按 `sha256` 复用未变文件记录/块/向量，仅重建变更文件、新增文件，清理已删除文件；`embedChunks` 在配置 embedding 时先清空 `embedding_model` 与当前模型不一致的旧向量再嵌入。
- **配置**：`KnowledgeProperties` / `application.yml` 增加 `min-vector-similarity`、`max-hits-per-source`、`vector-ef-search` 及对应 `SMART_RESUME_KNOWLEDGE_*` 环境变量默认值。
- **单测**：新增 `HybridHitRankerTest`、`KnowledgeRetrievalServiceSqlTest`、`KnowledgeRetrievalServiceTest`、`KnowledgeIngestionServiceRepositoryReindexTest`；扩展 `DocumentChunkerTest`、`EmbeddingGatewayTest`。JDK 21 下 `mvn -q -f backend/pom.xml test` 全量通过（退出码 0）。
- **未验证项**：本机 Docker 守护进程未运行，未能在真实 PostgreSQL 17 + pgvector 0.8.x 上执行 V32 迁移与 `EXPLAIN` 计划验证。部署后请执行：
  ```sql
  SELECT indexname, indexdef FROM pg_indexes
  WHERE tablename = 'knowledge_chunks' AND indexname LIKE 'idx_knowledge_chunks_embedding_hnsw%';
  EXPLAIN (ANALYZE, BUFFERS)
  SELECT c.id FROM knowledge_chunks c
  WHERE c.user_id = <uid> AND c.kb_id IN (<kb>) AND c.embedding_model = '<model>'
    AND c.embedding IS NOT NULL AND vector_dims(c.embedding) = 1024
  ORDER BY c.embedding::vector(1024) <=> '<vector>'::vector(1024) LIMIT 20;
  ```
  预期计划出现对应 `idx_knowledge_chunks_embedding_hnsw_1024` 的 Index Scan（小表时优化器可能仍选 Seq Scan，属正常）。外部数据库要求 pgvector ≥ 0.7（halfvec 索引）；≥ 0.8 才会启用迭代扫描，旧版自动跳过。
