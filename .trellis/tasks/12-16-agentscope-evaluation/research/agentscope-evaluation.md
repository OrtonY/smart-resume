# 后端 AI 框架选型评估：Spring AI / Spring AI Alibaba / AgentScope

日期：2026-12-16
结论先行：**不建议现在为了"维护"切到 AgentScope 重写现有 AI 层**。当前 backend 其实没有用到 Spring AI Alibaba（只有 BOM，零 import）；升级时应先把 Spring Boot/Spring AI 升级并对齐版本、去掉未使用的 Alibaba 1.x BOM。等真正做 RAG / 多步 Agent 前，再用一个小 spike 在 Spring AI 2.x 的 RAG 与 AgentScope Java 2.x 之间定夺——而且 Spring AI Alibaba 2.x 的底层已经转向 AgentScope Java，两者未来是同一内核，不是互斥路线。

---

## 1. 当前 backend 的 AI 技术栈（代码审计）

`backend/pom.xml`（2026-12-16，分支 `develop`）：

| 项 | 当前值 |
|---|---|
| Java | 21 |
| Spring Boot | 3.5.14 |
| Spring AI BOM | 1.1.7 |
| Spring AI Alibaba BOM | 1.1.2.2（仅在 `dependencyManagement` 引入） |
| AI 相关依赖 | `spring-ai-openai`、`spring-ai-ollama`、`spring-ai-client-chat`、`spring-ai-model-chat-memory-repository-jdbc` |
| 文档/解析 | PDFBox 3.0.7、POI 5.5.1、commonmark 0.28.0（用于简历导入/预览等，不是 RAG） |

源码导入统计（`backend/src/main/java`）：

- `com.alibaba.cloud.ai.*` 导入：**0 处**；pom 里也没有 `spring-ai-alibaba-*` 实际依赖。**Spring AI Alibaba 目前是"引了 BOM 但完全没用"的状态**。
- 实际只用 Spring AI 核心 API：`ChatModel`、`OpenAiApi`/`OpenAiChatModel`、`OllamaApi`/`OllamaChatModel`、`JdbcChatMemoryRepository`/`ChatMemory`/`MessageWindowChatMemory`、`Prompt`/`Message`、`BeanOutputConverter`、`RetryUtils`。
- AI 功能模块（`com.smartresume.ai`）：
  - `AiAgentService`（约 15KB）：核心「Agent」其实是 prompt 工程 + 流式输出的自定义实现（范围约束、建议 JSON 哨兵协议 `<<<SUGGESTIONS_JSON>>>`、Markdown 诊断），**没有工具调用、没有 ReAct/多步编排、没有 RAG**。
  - `AiChatServiceImpl`、`AiChatHistoryService`、`AiChatMemoryArchiveService`、`AiResumeScoringService`、`AiResumeTranslationService`、`AiCoverLetterService`。
  - 模型供应商适配：`OpenAiChatModelProvider`、`DeepSeekChatModelProvider`（走 OpenAI 兼容协议）、`OllamaChatModelProvider`；失败重试用 Spring AI `RetryUtils`。
  - 聊天记忆：Spring AI 的 JDBC Chat Memory Repository + 自定义表/归档；流式：`Flux`/SSE。
- 没有向量库、没有 embedding、没有 pgvector 依赖，也没有任何 Spring AI Alibaba Graph/Agent 框架代码。

**含义**：现在担心"Spring AI Alibaba 维护差"没有实际成本——项目并不依赖它。真正依赖的是 **Spring AI 核心** + 自研薄封装。

---

## 2. 三个候选的现状（截至 2026-12，来源见文末）

### 2.1 Spring AI
- Spring AI 1.1 线：GA 后持续维护，最新 1.1.8（2026-06）。
- Spring AI 2.0.0 GA：2026-06-12 发布，基线要求 **Spring Boot 4.0 / 4.1 + Spring Framework 7.0**。
- RAG 能力（1.1/2.x 通用）：离线 ETL 三件套 `DocumentReader`（PDF/Tika，覆盖 Word/PPT/HTML）→ `DocumentTransformer`（切分、元数据增强）→ `DocumentWriter`（写入 `VectorStore`）+ 在线检索（Advisor，1.1 起有 `VectorStoreRetriever` 等）；向量库包含 PGVector、Milvus 等；工具调用/MCP/结构化输出/Chat Memory 齐全。
- 适合：继续留在 Spring 生态、最小化新概念；RAG 走 Spring 自己的 ETL + PGVector（现有 PostgreSQL 可复用，需装 pgvector 扩展/换镜像）。

### 2.2 Spring AI Alibaba（SAA）
- 官方版本矩阵（java2ai.com/docs/versions）：
  - 1.x：`1.1.2.2`（2026-03-10）→ 对齐 Spring AI 1.1.2、Spring Boot 3.5.8/3.5.10。
  - 2.0.x：`2.0.3.0` → 对齐 Spring AI 2.0.3、Spring Boot 4.1.3。
  - 2.1.x：`2.1.0.1`（2026-11-29）→ 对齐 Spring AI 2.1.0、Spring Boot 4.2.0。
- 维护状态：**并非停止维护**——1.x 线更新停在 2026-03，确实落后；但 2.x 线在 2026 年持续发布（2.0.3.0 → 2.1.0.1，2026-11-29），2.1.0.1 还加入了声明式/条件式工具审批、延迟工具发现、结构化输出协商、上下文恢复等 Agent 能力。
- 战略定位：官方 2025-11 公开发文说明「Spring AI Alibaba 底层正升级到 AgentScope，定位是做好 Spring 与 AgentScope 的连接」；AgentScope 官方 FAQ 也写明「Spring AI Alibaba will adopt AgentScope-Java as its underlying engine；使用 SAA 的 Agentic API 升级后即可获得 AgentScope 能力，无需单独集成 AgentScope-Java」。

### 2.3 AgentScope
- **AgentScope Java**（`agentscope-ai/agentscope-java`，Java 版，非 Python）：
  - 2.0.0 GA：2026-07-10；2.0.3：2026-09-07；2.0.4 要求 JDK 17+，官方 BOM 对齐 Spring Boot 4.0.4；已有 2.1.0-beta。
  - 活跃度：GitHub 约 6.5k stars，推送频繁（2026-12-05 仍在提交）。
  - 核心：双层 Agent（`ReActAgent` 推理核心 + 有状态 Agent）、Tool/@Tool、Middleware、Permission System、Memory、Context/AgentState、模型 fallback、Harness（Workspace、Filesystem：`read_file`/`grep_files`/`glob_files`、Sandbox、Subagent、Skill、Plan Mode、Channel）。
  - RAG：`agentscope-extensions-rag-simple` 提供 PDFReader（PDFBox）、TikaReader（Apache Tika）、WordReader 等文档读取器，切分策略（如 PARAGRAPH，chunkSize/overlap），Embedding 适配与 5 个开箱向量库适配器；也可接外部知识库（百炼知识库、Dify、RAGFlow、HayStack）。2.1 阶段对"内置 RAG 固定管道"有调整，主推用工具 + 向量库 / subagent grep/read 的灵活方案（两条路线互补）。
- **AgentScope Python**（`modelscope/agentscope`）：有 `agentscope[rag]`（PDF/PPT/Word/Excel 解析、chunk、embedding、向量库），文档解析生态更全；但需要独立的 Python 服务与跨语言/部署成本，对当前 Java 后端是额外负担。

---

## 3. 迁移成本分析（如果现在切 AgentScope）

如果"现在切"指的是把现有 AI 层改成 AgentScope Java：

- 需要重写的部分：`ChatModelProvider`/Registry（OpenAI/DeepSeek/Ollama 适配改走 AgentScope 的 Model 适配器）、`AiAgentService` 的 prompt/流式/哨兵 JSON 协议（改用 AgentScope 的 ReActAgent/输出解析）、JDBC Chat Memory（改用 AgentScope 的 Memory/Session 存储或自实现桥接）、配置与供应商元数据、错误重试与模型 fallback。
- 现有 5 个 AI 服务（对话、评分、翻译、求职信、历史/归档）都直接调 `ChatModel`/`Prompt`，迁移面广但逻辑简单（主要是 prompt 调用）——属于"重写但无功能增益"。
- 版本联动：Spring Boot 3.5.14 → 4.x（Spring Framework 7）本身就是一次大版本升级；如果同时换 AgentScope Java（其 BOM 对齐 Boot 4.0.4）会放大变量，难以定位回归。
- 收益：现有功能没有多步工具调用/RAG/子 Agent 需求，AgentScope 的 ReAct/Harness/沙箱优势暂时用不上。

**结论：现在切换的收益接近 0，成本与风险不小。**

---

## 4. 对后续 RAG（文档 + 代码）的适配性

owner 的未来方向：用户上传文档与代码，提炼简历亮点、优化面试通过率；RAG 不是当前任务方向。评估要点：

| 维度 | Spring AI 2.x | AgentScope Java 2.x |
|---|---|---|
| 文档解析 | `DocumentReader`（PDF/Tika：Word/PPT/HTML 等）+ 切分器 | `rag-simple`：PDFReader/WordReader/TikaReader + 切分策略；或接百炼知识库/RAGFlow/Dify/HayStack |
| 向量库 | PGVector、Milvus 等（可复用现有 PostgreSQL，需 pgvector 扩展/镜像） | 5 个开箱向量库适配器；同样可接 PGVector；也可用外部 RAG 平台 |
| 代码类内容 | 无内置代码语义切分；需自建（tree-sitter/按语言与符号切分 + 元数据/路径/语言过滤），再用 ETL 入库 | 同样无内置代码语义切分；Harness 自带文件系统工具（read_file/grep_files/glob_files）+ Subagent + Sandbox，适合"让 Agent 探索用户上传的代码目录"，也可自定义 @Tool 调向量库 |
| 多步/工具型简历优化 | 工具调用/MCP/Advisor 可做，但编排需自己搭 | ReActAgent/Harness/Subagent/Memory/Skill 开箱，更适合"读简历→查文档/代码→提出亮点→改写"的链路 |
| 治理 | Spring Security/可观测性等生态顺滑 | Permission System、Middleware、沙箱、可观测性；也可经 SAA 2.x 接入 |

补充：
- **两条路线都缺"代码语义切分/解析"开箱能力**：无论选哪个，代码类上传都需要单独设计（按语言用 tree-sitter/AST 或基于文件/符号/块的切分 + 保留路径/语言/符号元数据；大文件/仓库要限制与沙箱解析）。这是后续 RAG 任务的真实工作量所在，不是框架选型能省掉的。
- 若后续需要 Agent 级能力（多步推理、工具调用、子 Agent、沙箱读代码），AgentScope Java 2.x 更合适；若只想先把文档 RAG 做起来、少引框架，Spring AI 2.x + PGVector 足够。
- 由于 **SAA 2.x 内核将采用 AgentScope Java**，选择"用 SAA 2.1.x 的 Agentic API"≈"经 Spring 胶水用 AgentScope"：如果不想脱离 Spring 习惯又想获得 AgentScope 能力，这是成本较低的折中。

---

## 5. 建议路线（分阶段）

**阶段 0（本次只评估，不改代码）**：保留现状，不切框架。

**阶段 1（后端版本升级）**——只做升级，不换 AI 框架：
1. 选一组对齐的版本：Spring Boot 4.x + Spring AI 2.x（按 Spring AI 2.0/2.1 的基线选，例如 Spring Boot 4.1 + Spring AI 2.0.x，或按 SAA 2.1 的 Boot 4.2 + Spring AI 2.1）；Java 21 满足要求。
2. 升级时**保留现有自研 prompt 封装**（AiAgentService 等），适配 Spring AI 2.x API 变化；补齐测试。
3. **移除未使用的 `spring-ai-alibaba-bom`**（现在零 import、零依赖，留着只会造成版本对齐负担；以后真用再按需引入 2.x）。
4. 评估 Spring AI 1.1.8 小版本线作为低风险替代：如果不想立刻吃 Boot 4/Spring AI 2 的大升级，可以先升到 1.1.8 保持稳定，同时把 Alibaba BOM 去掉；Boot 4 升级单独排期。

**阶段 2（新增 RAG/Agent 前）**——用 spike 定夺：
- 用同一份样例（若干 PDF/Word 文档 + 一个小代码项目）各做一次最小验证：
  - A：Spring AI 2.x ETL + PGVector（现有 PostgreSQL 加 pgvector）+ 检索拼提示；
  - B：AgentScope Java 2.x（rag-simple 或 自定义 @Tool + 向量库，Harness 读代码目录），或 SAA 2.1.x 的 Agentic API。
- 按结果选：只做文档 RAG → A 最省；要做「读简历 + 查文档/代码 + 多步改写」→ B/AgentScope 生态更顺手。

**不要**做的：为"维护"把 Java 后端改成 Python AgentScope 服务（引入第二语言运行时、部署与鉴权成本，当前无必要）；也不要同时做 Boot 4 大升级 + AgentScope 迁移（变量叠加难定位）。

---

## 6. 风险与注意

- **版本矩阵**：Spring AI 2.0 GA 基线 Boot 4.0/4.1；SAA 2.0.x 对齐 Boot 4.1.3 / Spring AI 2.0.3；SAA 2.1.x 对齐 Boot 4.2.0 / Spring AI 2.1.0；AgentScope Java 2.0.x 官方 BOM 对齐 Boot 4.0.4（JDK 17+）。升级选型时必须锁一组互相匹配的版本，不要混搭。
- **Alibaba 1.x 线较旧**（1.1.2.2 停在 2026-03-10，对齐 Spring AI 1.1.2），虽然现在没用，但继续挂在 pom 里会误导后人；建议移除。
- **Boot 4 升级风险**：Spring Framework 7 + 依赖生态兼容，应单独一个任务/PR 验证。
- **RAG 基础设施**：pgvector 扩展或向量库镜像、向量维度/嵌入模型选择、文档解析安全（大小/格式/沙箱，防提示注入）、用户知识库的租户隔离；若用 AgentScope Harness 的文件系统/沙箱能力，需确认部署环境的沙箱权限模型。
- **代码类文档**：需要单独的代码切分方案（tree-sitter/AST、语言与符号元数据），两框架均不内置；务必在 RAG 任务里单列。
- 以上版本与活跃度信息来自公开网页（2026-12），落地前以 GitHub 仓库/官方文档与 Maven Central 实际版本再核对一次。

---

## 7. 一句话结论

当前后端**没有实际使用 Spring AI Alibaba**，升级时先升 Spring Boot 4.x + Spring AI 2.x 并移除未用的 Alibaba 1.x BOM，不必现在切 AgentScope；等要做 RAG/Agent 时，按 spike 在 Spring AI 2.x（文档 RAG + PGVector）与 AgentScope Java 2.x（多步/工具/代码探索；也可经 Spring AI Alibaba 2.1.x 接入同一内核）之间做决定。

---

## 来源
- AgentScope Java Release Notes（2.0 GA 2026-07-10、2.0.3 2026-09-07 等）：https://java.agentscope.io/v2/zh/docs/others/release-notes
- AgentScope Java 2.0 RAG（Simple：reader/chunker/embedding/5 个向量库适配器）：https://java.agentscope.io/v2/en/integration/rag/simple
- AgentScope FAQ（AgentScope-Java 与 Spring AI Alibaba 关系）：https://docs.agentscope.io/en/versions/1.0.21/others/faq
- AgentScope Java GitHub（仓库与活跃度）：https://github.com/agentscope-ai/agentscope-java
- Spring AI Alibaba 版本与依赖矩阵：https://java2ai.com/docs/versions
- Spring AI Alibaba Changelog（2.1.0.1 2026-11-29；1.1.2.2 2026-03-10）：https://github.com/alibaba/spring-ai-alibaba/blob/main/CHANGELOG.md
- Spring AI 2.0.0 GA（2026-06-12，Boot 4.0/4.1，Framework 7.0）：https://spring.io/blog/2026/06/12/spring-ai-2-0-0-GA-available-now/
- 阿里云文章《Two Open-source Projects were Awarded at WIC》：Spring AI Alibaba 底层升级到 AgentScope、定位为 Spring 与 AgentScope 的连接：https://www.alibabacloud.com/blog/two-open-source-projects-were-awarded-at-the-world-internet-conference-in-wuzhen_602673
- Spring AI 2.0 RAG ETL/Advisor/向量库介绍（腾讯云社区）：https://cloud.tencent.com.cn/developer/article/2727825
- AgentScope Java 2.1 从 RAG 到多路检索（内置管道调整、subagent grep/read + 自定义 @Tool）：https://cloud.tencent.com.cn/developer/article/2701241
