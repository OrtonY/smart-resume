# LangChain4j 评估：是否比 AgentScope 更适合本项目

日期：2026-12-16
结论先行：**LangChain4j 确实值得作为后续 RAG 层的头号候选项**——它是与 Spring AI 同层的 Java LLM 应用框架（直接竞品），生态和迭代速度目前最强；而 AgentScope Java 是更高一层的多智能体运行时，和 LangChain4j 不是同一层的东西。对当前项目：**不中断正在进行的 Spring Boot 4.2 + Spring AI 2.1 升级**，也不切 AgentScope；在正式做 RAG 前用一次 spike 对比 **Spring AI 2.1 vs LangChain4j 1.25**（同一组文档+代码样例），按结果决定 RAG 层的框架。

---

## 1. 三个框架的分层（关键认知）

| 层 | 框架 |
|---|---|
| LLM 应用框架层（怎么调模型、做 RAG、工具、AI 服务） | **Spring AI**、**LangChain4j** |
| 多智能体运行时（一群 Agent 自治协作、沙箱、HITL、分布式状态） | **AgentScope Java**（Spring AI Alibaba 2.x 底层也在转向它） |

当前项目的需求（对话、评分、翻译、求职信 + 未来「上传文档/代码 → 检索 → 改写简历」）属于**单体 LLM 应用**，主要在 Spring AI 与 LangChain4j 之间选；AgentScope 是"多 Agent 协作 + 沙箱"这个更高层的方案，单体 RAG 用它属于杀鸡用牛刀。

## 2. LangChain4j 现状（截至 2026-12）

- 版本：**1.25.0**（2026-12-10/11 发布；BOM lastUpdated 2026-12-11），2026 年从 1.10 一路迭代到 1.25，节奏非常快（12 月 10 天内发了 3 个版本）。Apache 2.0，Java 17+。
- 社区：GitHub ~**13.5k stars / 2.7k forks**（2026-12），2026-12 仍在活跃提交；Open Issues 1k+。
- Spring Boot 支持：**双 starter**——
  - Spring Boot 4：`langchain4j-spring-boot4-starter`（集成 starter 命名 `langchain4j-{integration}-spring-boot4-starter`，如 `langchain4j-open-ai-spring-boot4-starter`、`langchain4j-ollama-spring-boot4-starter`）
  - Spring Boot 3：`langchain4j-spring-boot-starter`
  - 注意：集成/ starter 模块版本走 beta 线（如 `1.25.0-beta35`），核心 `langchain4j` 是稳定 1.x。
- Jackson：**默认 Jackson 2**；Jackson 3 是 opt-in（1.20 起加 `langchain4j-jackson3` 依赖即切换，不加则行为不变）。这与 Boot 4/Spring AI 2.1 默认 Jackson 3 的现状需要注意组合方式。
- 能力：
  - **AI Services**：声明式 `@AiService` 接口（`@SystemMessage`/`@UserMessage`、`@Tool`、`@MemoryId`、RAG `ContentRetriever`、guardrails、structured outputs、observability、testing mocks）。
  - 生态：**20+ LLM provider**、**30+ 向量/嵌入存储**（含 `langchain4j-pgvector`）、MCP（client+server）、`langchain4j-agentic-*`（`AgenticServices`：顺序/并行/循环/监督/HITL/A2A、持久化 AgenticScope）、guardrails（工具输入输出护栏）、tool approval/compensation、非阻塞 AI Service（1.20 起）。
  - **RAG**：`ApachePdfBoxDocumentParser`、`ApacheTikaDocumentParser`（默认，覆盖面广）、`DocumentSplitters.recursive`/段落切分、`ContentRetriever`/`RetrievalAugmentor`/query routing/rerank、`langchain4j-easy-rag`；文档解析与向量库选择是三家 Java 框架里最广的。
  - **代码类内容**：和 Spring AI/AgentScope 一样**没有内置的语言级代码切分器**（仓库 issue #1228 "Add language code splitter" 长期未内置）——代码上传仍需自建 tree-sitter/AST 或按文件/符号切分 + 元数据。

## 3. 与 Spring AI 2.1 / AgentScope Java 对比要点

| 维度 | Spring AI 2.1 | LangChain4j 1.25 | AgentScope Java 2.x |
|---|---|---|---|
| 定位 | Spring 官方 AI 集成层 | 社区驱动、框架中立的 Java AI 库 | 多智能体自治运行时 |
| 版本/活跃 | 2.1.0 GA（2026-11-20），Boot 4.2 基线 | 1.25.0（2026-12），迭代最快 | 2.0 GA（2026-07），2.0.3/2.1-beta，企业底座 |
| Boot 3/4 | 2.0 起绑 Boot 4（Boot 3 只能留 1.1.x） | **Boot 3 / Boot 4 双 starter** | Boot 4（官方 BOM 对齐 Boot 4.0.x） |
| 核心抽象 | ChatClient + Advisor 链 | `@AiService` 声明式接口 | ReActAgent / HarnessAgent |
| 生态广度 | 主流 | **20+ provider / 30+ 向量库（最广）** | 6 类模型 + 集成 |
| 多 Agent | 需借助 SAA/AgentScope | agentic 模块（工作流式编排、HITL、A2A） | **原生多 Agent + 子 Agent + 沙箱 + 分布式状态** |
| RAG | ETL + Advisor + VectorStore | parsers/splitters/retrievers/augmentor + 30+ store | rag-simple + Harness 文件工具/子 Agent |
| Jackson 3 | 默认 Jackson 3 | 默认 Jackson 2，`langchain4j-jackson3` opt-in | 需查（以文档为准） |
| 可靠性资料 | 2026-10 有基准显示 Spring AI 2.0.1 在 15 种失败场景下满足一致性契约 72/77，LangChain4j 1.21 默认 47/77（显式配置 51/83）——说明 Spring AI 错误处理一致性更稳，LangChain4j 在演进中 | | 面向多 Agent 生产（沙箱/HITL/持久化） |

（数据截至 2026-12，Star/版本会波动；落地前用 Maven Central/GitHub 再核对。）

## 4. 对当前项目的建议

1. **不打断正在进行的升级**：现在分支 `feature/spring-boot-4-spring-ai-2-upgrade` 正在做 Spring Boot 4.2 + Spring AI 2.1，先完成并验证。现有 AI 层很薄（5 个 AI 服务 + 3 个 provider 适配 + JDBC 对话记忆 + BeanOutputConverter），先让它在 Boot 4 上跑通。
2. **不切 AgentScope**：它是多智能体运行时，当前需求用不到；未来若做"多角色/自主读代码 + 沙箱"再评估，且可与 LLM 应用框架分层组合。
3. **LangChain4j 作为 RAG 阶段的头号候选**：
   - 如果未来 RAG 要覆盖更多文档格式/向量库、想用声明式 `@AiService` + `ContentRetriever`/guardrails/agentic 工作流，LangChain4j 的生态与特性比 Spring AI 更全。
   - 建议在正式开发 RAG 前做一次 spike：同一组样例（几份 PDF/Word + 一个小代码项目），A：Spring AI 2.1 ETL + PGVector；B：LangChain4j 1.25（Boot 4 starter + PGVector + Tika/PDFBox parser + ContentRetriever/AiService）。按结果定 RAG 层框架。
   - 若要**整体从 Spring AI 换到 LangChain4j**：当前 AI 代码迁移面可控（改 provider 适配、AI Service 装配、对话记忆、结构化输出），但要注意：starter 走 beta 版本线、迭代很快要锁版本、Jackson 2/3 与 Boot 4 的组合（加 `langchain4j-jackson3` 或保持 Jackson 2），以及不要两套 LLM 框架同时承担同一职责。
4. **代码类内容的真实工作量**：无论选 Spring AI 还是 LangChain4j，都缺内置代码语义切分——需要单独设计（tree-sitter/AST 或按文件/符号/块切分 + 语言/路径元数据），这部分不是换框架能省掉的。

## 5. 一句话
LangChain4j 比 AgentScope 更贴近本项目当下的"Spring Boot 后端 + 单体 LLM 应用"形态，生态和迭代也最强，值得作为后续 RAG 的首选候选；但不必现在切，先把 Spring AI 2.1 升级跑通，做 RAG 前用 spike 在 Spring AI 2.1 与 LangChain4j 1.25 之间定夺。

## 来源
- LangChain4j BOM（1.25.0，2026-12-11）：https://repo1.maven.org/maven2/dev/langchain4j/langchain4j-bom/maven-metadata.xml
- LangChain4j GitHub（~13.5k stars）：https://github.com/langchain4j/langchain4j
- LangChain4j 1.25.0 release notes：https://newreleases.io/project/github/langchain4j/langchain4j/release/1.25.0
- LangChain4j Spring Boot 集成（Boot 4 starter）：https://docs.langchain4j.dev/tutorials/spring-boot-integration/
- LangChain4j PGVector：https://docs.langchain4j.dev/integrations/embedding-stores/pgvector/
- LangChain4j OpenAI-compatible / Spring Boot 4 starter：https://docs.langchain4j.dev/integrations/language-models/openai-compatible/
- LangChain4j code splitter issue（未内置）：https://github.com/langchain4j/langchain4j/issues/1228
- 2026 Java 大模型框架选型横评（Spring AI vs LangChain4j vs AgentScope Java）：https://blog.csdn.net/weixin_43128865/article/details/169843427
- 2026 LangChain4j 1.20.0 Jackson 3 opt-in 说明：https://www.cnblogs.com/karuham/articles/22909242
- LangChain4j 1.15.0 加入 Spring Boot 4 依赖：https://newreleases.io/project/github/langchain4j/langchain4j/release/1.15.0
- LLM 调用一致性基准（Spring AI 2.0.1 vs LangChain4j 1.21）：https://export.arxiv.org/abs/2610.25480
