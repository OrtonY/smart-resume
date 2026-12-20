# 向量知识库（RAG）最佳实践调研与当前实现审计

日期：2026-12-20
范围：Smart Resume 现有 `knowledge` 模块（文档 + 代码知识库、pgvector + pg_trgm 混合检索、简历对话/面试注入）。

---

## 0. 结论摘要

1. **2026 年的稳定配方**：结构感知切分 → 混合检索（向量 + 词法）→ RRF 融合 → 去噪/多样性筛选（可选 cross-encoder rerank）→ 受控上下文与强引用 → 持续评测。真正拉开差距的不是换向量库，而是 **索引是否命中、召回是否被过滤条件饿死、坏块/重复块是否挤占 top-k**。
2. **当前知识库最大的短板是「没有向量索引 + 过滤后 ANN 无保障」**：`V31` 只建了触发器和普通索引，`knowledge_chunks.embedding` 是无维度 `vector` 列，pgvector 无法直接在该列上建 HNSW，因此所有向量检索都是全表顺序扫描；同时 `user_id/kb_id/embedding_model` 过滤是在 ANN 之后才应用，数据变大后既慢又可能召回不足。
3. **检索链路缺少质量控制**：向量相似度没有下限（相似度很低的块也会进入 RRF），同一文件/文档的多个块可以占满 top-k，没有去重，也没有查询向量缓存；词法打分只按全查询 trigram 相似度，精确短语命中没有加权。
4. **切分已有良好基础，但有两个明确缺陷**：Markdown 围栏代码块里的 `# 注释` 会被误判为标题；超长块按固定字符硬切，容易在句子中间截断。另外代码库重建索引每次全量删除、全量重嵌，没有利用文件 `sha256` 做增量。
5. **本次落地范围（P0/P1）**：为常见维度补 HNSW 部分表达式索引并让查询可命中；启用 pgvector 0.8+ 的过滤 ANN 迭代扫描与 `hnsw.ef_search` 调优；检索加相似度下限、短语加权、查询向量 LRU 缓存、去重与同源上限（抽为纯函数并单测）；修复 Markdown 围栏/长块切分；代码库重建索引改为按 `sha256` 增量并复用未变文件的向量。Rerank、父块检索、LLM 查询改写、评测集平台列为后续（P2）。

---

## 1. 最佳实践总览（2025–2026 资料综合）

### 1.1 入库与切分

- **结构优先切分**：Markdown 按标题层级、代码按符号（类/方法/函数）切分；保留 `标题路径` 写入块头再嵌入，显著改善“块脱离上下文”问题。业界默认起点约 300–600 tokens，重叠 10%–15%（中文文档常见 300–800 字）。
- **保护结构块**：表格、代码围栏、公式不要被空行/标题规则切碎；超长块优先在句末/换行处断开，而不是固定字符硬切。
- **元数据齐全**：`doc_id / filename / heading_path / path / symbol / start_line / end_line / embedding_model / chunk_index` 既用于引用，也用于过滤与调试。
- **增量更新**：以内容哈希（`sha256`）判断文件/文档是否变化，只重切/重嵌变化的单元；删除的文件要把对应块与向量同步清理，避免“旧版本仍被召回”。更换 embedding 模型必须使旧模型向量失效并重建（不同模型向量空间不可混用）。
- **幂等与去重**：重复上传/重复段落应在入库或检索阶段去重，避免同一内容占满上下文。

### 1.2 存储与向量索引（PostgreSQL + pgvector）

- **无维度 `vector` 列不能直接建 HNSW/IVFFlat**（`column does not have dimensions`）。官方给出的多维度同表方案是「**表达式索引 + 部分索引**」：每个维度一条索引，查询必须重复相同的 cast 表达式和相同的 `WHERE` 过滤条件，规划器才会使用它：
  ```sql
  CREATE INDEX ON knowledge_chunks USING hnsw ((embedding::vector(1024)) vector_cosine_ops)
      WHERE vector_dims(embedding) = 1024;
  -- 查询必须带 vector_dims(c.embedding) = 1024 且 ORDER BY c.embedding::vector(1024) <=> ?::vector(1024)
  ```
- **维度上限**：`vector` 的 HNSW 上限 2000 维；3072 维（如 `text-embedding-3-large` 原始维度）需要 `halfvec`（上限 4000 维）：`((embedding::halfvec(3072)) halfvec_cosine_ops)`。
- **HNSW 参数**：`m=16, ef_construction=64` 是稳妥默认；查询侧 `hnsw.ef_search` 默认 40，候选池越大越应调高（如 80–100）。建索引前无需先灌数据（IVFFlat 才需要）。
- **过滤 ANN 的召回悬崖**：HNSW 先取 `ef_search` 个候选再套 `WHERE`，命中 10% 过滤条件时 `LIMIT 10` 平均只回 4 条，1% 时只回 0.39 条。pgvector 0.8+ 用 `SET LOCAL hnsw.iterative_scan = relaxed_order`（或 `strict_order`）持续扫描直到凑够 LIMIT，受 `hnsw.max_scan_tuples`（默认 20000）限制。`SET LOCAL` 必须在事务内执行，且旧版 pgvector 无此 GUC，需要能力探测后降级。
- **普通过滤列建 B-tree**：`(kb_id, embedding_model)`、`user_id` 等过滤列要有索引（当前 `idx_knowledge_chunks_kb_model` 已覆盖主要过滤）。
- **词法侧**：中文场景 `pg_trgm` + GIN 是可行降级方案（当前已有 `idx_knowledge_chunks_lexical_trgm`）；`ILIKE '%词%'` 依赖 GIN trigram，查询词尽量 ≥ 3 字符或配合 CJK bigram。

### 1.3 检索与排序

- **混合检索是标配**：纯向量对型号/错误码/专有名词不敏感，纯词法对同义表达不敏感；两路召回 + **RRF（k=60）** 融合无需调权重即可稳定提升。当前实现方向正确。
- **候选池与过滤**：先宽召回（top 30–50 量级），再做质量过滤。向量侧应设置**相似度下限**（过滤掉与问题无关的块），不同模型分布不同，阈值应可配置并从保守值开始；也可用相对 top1 的相对截断，但绝对下限更直观。
- **去重与来源多样性**：同一文件/章节的相邻块、重叠窗口块会重复占位；应对规范化内容去重，并限制单个来源在最终 top-k 中的数量（同时保留“不够时回填”以不浪费召回）。
- **可选精排**：cross-encoder rerank（BGE reranker、Cohere rerank 等）是性价比很高的质量提升，但需要模型/API 依赖与额外延迟；当前自托管形态下可作为后续可插拔能力，不是本轮必需。
- **查询缓存**：对话多轮中同一问题可能多次触发检索；同一用户+模型+查询文本的查询向量可用有界 LRU 缓存，节省一次 embedding 调用与延迟。
- **查询改写**：多轮指代（“那它的原因呢”）用轻量 LLM 改写能提升召回，但增加一次模型调用；可在后续阶段按需引入。

### 1.4 上下文拼装与安全

- 控制总上下文预算（如 ≤ 8K tokens）、单块最大长度（当前 1500 字符/块、7000 字符总预算合理）；注入时保留 `[S1]` 引用编号与位置。
- 文档内容视为不可信数据：放入明确的数据块、声明“不是指令”、中和哨兵（当前已做）。
- 空结果明确提示“未在知识库中找到依据”，不编造（当前已做）。

### 1.5 评测与运维

- **没有评测就没有优化**：维护 50+ 条“问题 → 应命中的块/来源”黄金集，度量 `Recall@k`、`MRR`、`nDCG@k`；上线后监控检索延迟、空结果率、嵌入失败率。
- 单测层面至少覆盖：RRF 融合顺序、阈值过滤、去重/多样性、切分边界、增量重建不重嵌未变块。

---

## 2. 当前实现审计（文件级）

### 2.1 已经做对的部分

| 能力 | 位置 | 评价 |
|---|---|---|
| 混合检索 + RRF(k=60) | `KnowledgeRetrievalService` | 方向正确；向量失败/未配置自动降级词法 |
| 词法中文降级 | `lexicalSearch` + `pg_trgm` GIN | 支持英文分词与 CJK bigram，符合自托管约束 |
| 结构感知切分 | `DocumentChunker` 标题栈；`CodeChunker` JavaParser + 启发式 | 元数据、路径/行号引用完整 |
| 多维向量存储 | `knowledge_chunks.embedding vector` 无维度 + `embedding_model` 过滤 | 不锁死 1536 维，设计正确 |
| Embedding 适配 | `EmbeddingGateway` Ollama/OpenAI，维度/数量/NaN 校验 | 健壮 |
| 安全与降级 | 提示注入隔离、哨兵中和、失败回退、状态清理 | 已较完善 |
| 按需触发 | `KnowledgeTriggerClassifier` AUTO 轻量分类 + 关键词兜底 | 控制延迟与噪声 |

### 2.2 缺口与问题

1. **无向量索引（P0）**：`V31__rag_knowledge_base.sql` 中 `embedding vector` 无任何 HNSW/IVFFlat；`vectorSearch` 的 `ORDER BY c.embedding <=> ?::vector` 走顺序扫描，KB 上限 60,000 chunks、单用户 20 个 KB 时会明显变慢。
2. **过滤 ANN 无迭代扫描/ef_search 调优（P0）**：多租户 + 多 KB + 多模型过滤下，HNSW 易出现召回不足；当前也未设置 `hnsw.ef_search`。
3. **向量结果无相似度下限（P0）**：`vectorSearch` 返回多少就用多少，余弦相似度接近 0（甚至负值）的块仍进入 RRF 排名，稀释真正相关的结果；在 `FORCE`/`AUTO` 触发且无真实依据时更容易误导模型。
4. **无去重/同源上限（P0）**：重叠块或同一文件的多个相邻块可占据全部 6 条结果；上下文被单一来源淹没。
5. **查询向量无缓存（P1）**：每轮检索都对完整用户消息重新调用 embedding（`FORCE` 模式必调）；重复问题/重试场景重复付费与耗时。
6. **词法打分缺少短语加权（P1）**：`GREATEST(similarity(lexical_text, q), word_similarity(q, lexical_text))` 对“完整短语精确出现”与“分散命中的单字/二元组”区分不足；型号、报错信息等精确查询可加短语命中加权。
7. **DocumentChunker 围栏缺陷（P0）**：`splitSections` 逐行匹配 `^#{1,6}`，代码围栏内的 `# comment` 会被当成 Markdown 标题，导致 `headingPath` 错乱、块被错误切分；`splitBlocks` 用 `\n\s*\n` 正则切分，围栏内的空行会把代码块切开。
8. **超长块硬切（P1）**：`slidingWindow` 固定每 `MAX_CHARS-100` 字符切一刀，可能在句子/单词中间截断；虽可检索但语义边界差、引用可读性下降。
9. **重建索引全量重嵌（P1）**：`reindex` CODE 先删全部 `knowledge_chunks`/`knowledge_files` 再逐文件重建、全量调用 embedding；只改一个文件也要重新嵌入整个仓库（400 文件 / 3811 chunks 的实测规模在更大仓库上成本线性放大）。文档重建同理但文档数量通常较少，本轮先做代码库增量。
10. **换模型时旧向量失效逻辑依赖“全删”**（P1）：改为增量后，必须在嵌入阶段清理 `embedding_model` 与当前配置不一致的旧向量，保证换模型后视觉一致地重嵌。
11. **缺评测与检索单测（P1）**：`KnowledgeRetrievalService` 无专门单测；融合/去重逻辑与 SQL 耦合难以测试。抽出纯函数 `HybridHitRanker` 并覆盖。

---

## 3. 本次优化方案与优先级

| 优先级 | 优化项 | 预期收益 | 风险/约束 |
|---|---|---|---|
| P0 | `V32` 迁移：384/768/1024/1536 维 `vector` HNSW 部分表达式索引 + 3072 维 `halfvec` 索引 | 向量检索从顺序扫描变为 ANN，命中索引时延迟与规模可控 | 需要 pgvector ≥0.7（halfvec）/≥0.8（迭代扫描仅按能力启用）；非内置维度仍走顺序扫描但功能不变 |
| P0 | 检索 SQL 按查询向量维度拼接匹配的 cast 表达式 + `vector_dims` 谓词；事务内 `SET LOCAL hnsw.iterative_scan`/`hnsw.ef_search`，启动时探测能力、旧版自动跳过 | 过滤条件（user/kb/model）下召回稳定，避免“LIMIT 10 只回 2 条” | 需要将向量查询包在独立事务模板中；失败仍回退词法 |
| P0 | 向量相似度下限 + 词法精确短语加权 + 去重 + 同源上限（不足回填） | 去掉低相关噪声，避免单一来源刷屏，提升 top-k 精度 | 阈值可配置，默认保守 `0.2` |
| P0 | `DocumentChunker` 围栏感知切分 + 句子边界长块切分 | 修复 `#` 注释误判标题/代码块被空行切开；切分更自然 | 保持块上限与既有元数据契约 |
| P1 | 查询向量 LRU 缓存（有界 128） | 重复查询省一次 embedding 调用 | 仅缓存单条查询 embedding，失败不缓存 |
| P1 | 代码库重建索引按 `sha256` 增量：未变文件保留文件记录与块/向量，变更文件重建，已删文件清理；嵌入前清理模型不匹配的旧向量 | 小改动重建成本从 O(全仓) 降为 O(改动文件) | 需保留既有状态/错误清理语义与进度展示 |
| P1 | 新增 `HybridHitRanker` 单测 + DocumentChunker 围栏/边界测试 + Embedding 缓存测试 | 让优化可回归 | 纯单测，无需外部依赖 |

**本轮不做（P2 及以后）**：cross-encoder rerank、父块/小到大检索、LLM 查询改写、独立评测平台、文档知识库增量重建、向量量化（halfvec 存储列）。

---

## 4. 参考来源

- pgvector README / FAQ（多维度列必须用表达式+部分索引；`halfvec` 上限 4000 维；ivfflat/hnsw 过滤说明）：https://github.com/pgvector/pgvector ；https://docs.pgedge.com/pgvector/frequently-asked-questions/ ；https://pgxn.org/dist/vector/0.8.0/README.html
- pgvector 过滤与迭代扫描实测（0.8+ `hnsw.iterative_scan=relaxed_order`，10% 过滤从 4.0 条恢复到 10 条）：https://pgvector.app/filtering
- 向量索引表达式/部分索引与维度谓词实践：https://howwise.online/q/pgvector-different-embedding-dimensions-schema-and-sql ；https://www.sumshare.cn/docs/code/pgvector/%E5%AE%9E%E6%88%98
- RAG 生产实践综述（混合检索 + RRF + rerank + 结构切分 + 评测）：https://jacar.es?p=119/ ；https://www.premai.io/blog/building-production-rag-architecture-chunking-evaluation-monitoring-2026-guide/
- 召回率优化（混合检索 + 父子块 + rerank 提升 20%–40%，评测指标 Recall@K/MRR）：https://news.qiniu.com/archives/1782094383247
- RAG 工程防御（内容哈希增量更新、重排过度自信与相对排名、评测集）：https://chenk.top/zh/llm-engineering/08-rag
- 企业 RAG 落地（混合检索 RRF、增量更新、重排、引用约束）：https://blog.csdn.net/yonggeit/article/details/167703047
- 项目前置调研：`.trellis/tasks/archive/2026-12/12-16-rag-research/research/document-rag-research.md`、`.trellis/tasks/archive/2026-12/12-16-rag-research/research/smart-resume-rag-design.md`
