# 代码 RAG 外部调研：开源方案、基准证据与 AgentScope 评估

日期：2026-12-16
适用项目：Smart Resume（Spring Boot 4.2 / Spring AI 2.1 / Java 21 / PostgreSQL / 多用户 / Docker Compose 自托管）

结论先行：
1. **代码 RAG 不是「把源码切块做向量检索」**。行业已经收敛到分层混合：词法扫描（grep/glob）＋ 结构信息（AST/符号/RepoMap）＋ 语义向量（可选）＋ Agent 多轮工具探索。
2. **纯 Agentic grep 也不够**。2026 年的 Agent Retrieval Bench 显示，主流交互式 Coding Agent 有 27%–35% 的任务整条轨迹从未读到正确文件；**先用低成本预检索/RepoMap 把「种子上下文」放到模型眼前，再让模型按需 grep/read**，显著优于任何单一路线。
3. **对 Smart Resume 的「简历优化 + 面试表达」场景，代码 RAG 的核心目标是理解与讲述，不是改代码**。因此 RepoMap（项目骨架/模块职责）＋ 只读代码工具（grep/read/outline）＋ 引用溯源 的优先级高于向量索引；向量索引用于「按语义找入口」的补充。
4. **大仓库不要「上传即全量处理」**。必须做：上传包安全校验 → 忽略与过滤 → 分层索引（大仓降级为轻索引）→ 异步任务 → 配额/超时/不执行代码 → 增量重传。细节见 `smart-resume-rag-design.md`。
5. **AgentScope Java 2.x 能力匹配「Agent 实时探索代码」的设想，但不建议 v1 直接引入**。Spring AI 2.1 自带的 `ChatClient` + `ToolCallingAdvisor` + `@Tool` 已能实现只读工具多轮循环与流式输出；AgentScope 的价值在子 Agent、沙箱、长时任务与上下文压缩，建议用 Phase 0 spike 对比后再决定，且只作为「代码研究子能力」接入，不替换现有 `AiChatService`。

---

## 1. 四条技术路线与代表实现

| 路线 | 代表 | 核心机制 | 擅长 | 短板 |
|---|---|---|---|---|
| 语义向量索引 | Cursor Index、Windsurf、Augment、Continue.dev | 切块 + embedding 近邻检索（仓库级命名空间） | 「意思相近」的概念查询：登录过期 → sessionExpired | 标识符精确匹配弱；结构性事实（谁调用谁）几乎没有；索引维护/过期/成本；代码样板重复会淹没语义 |
| Agentic grep | Claude Code、Codex CLI、Devin | 模型自主调用 glob/grep/read/ls，多轮渐进逼近 | 精确符号、跨文件追踪、永远最新、零预处理 | 依赖模型推理与工具调用能力；大仓多轮 token/延迟高；可能 30% 左右任务失焦；结果不可复现 |
| 结构/符号/图索引 | Aider RepoMap、LSP/SCIP、Sourcegraph Cody/Zoekt、CodeGraph、GitNexus、ast-grep、Probe | tree-sitter/AST 抽符号，依赖图排序或图查询；trigram 索引加速正则 | 全局骨架、定义/引用、影响面；紧凑预算下密度高 | 动态派发/反射/多语言解析弱；建索引有成本；不擅长业务意图 |
| 混合 | Cursor（semantic + Instant Grep）、Sourcegraph Amp、Windsurf Fast Context、多数企业工具 | 多路召回 + Agent 自主选路 | 生产环境综合效果最好 | 工程复杂度、需要评测与调参 |

关键事实：
- **Claude Code 早期用过 RAG + 本地向量库，后来移除**。创建者 Boris Cherny 公开表示 agentic search 通常效果更好，且更简单，没有安全、隐私、时效性和可靠性问题；工具集就是 Glob / Grep（底层 ripgrep，输出模式与 `head_limit` 控量）/ Read（按行区间读）。来源：Anthropic 工程师公开访谈与 X 帖、Anthropic《Effective Context Engineering for AI Agents》。
- **Cursor 没有放弃语义检索**，而是组合使用：官方博客称语义搜索平均带来约 +12.5% 准确率提升，在大仓库（1000+ 文件）收益更明显（第三方整理数据，方向性参考）。
- **Aider RepoMap**：用 tree-sitter 提取每个文件的类/函数/签名，按文件依赖图做图排序，选出能塞进 token 预算（默认 1k，随对话动态扩张）的最重要部分，每次请求随提示发送。它不替代读文件，而是让模型知道「该读哪个文件」。
- **Sourcegraph**：Zoekt（trigram 索引）支撑大规模精确/正则搜索；Cody/Amp 在代码图 + 搜索之上叠加 Agent。说明「词法索引」在超大仓库仍然有价值，只是它不是 embedding。

---

## 2. 论文与基准证据（截至 2026-12）

### 2.1 CodeRAG-Bench（arXiv:2406.14497）
- 覆盖基础编程、开放域库、仓库级（RepoEval、SWE-bench-Lite）任务，25M 文档池。
- 给「黄金上下文」时 GPT-4o 在 SWE-bench 上绝对提升约 27.4%，但检索器在开放池里经常找不回来——**瓶颈在检索而非生成**。
- 预切块 200–800 token 普遍最好；检索过多文档会引入噪声，反而降低效果；BM25 在关键词重叠高的任务上有竞争力，稠密检索在开放域语义任务更强。
- 启示：上下文不是越多越好，需要预算与去噪；词法路不能省。

### 2.2 Agent Retrieval Bench（NUS & PKU，arXiv:2607.24882，2026）
- 25 个真实仓库、308 个提交快照、39.2 万文件、约 800 万代码切片；345 个正向任务（code2test、comment2context、trace2code、edit2ripple）＋ 82 个「无黄金文件」防守样本。
- 交互式 Agent 真实轨迹：OpenAI strict-context agent 平均读 3.2 个文件，**35.2%** 的样本从未读到黄金文件；Codex CLI 为 **27.2%–29.3%**；成功样本首次命中中位数在第 2–3 步。
- 检索模型：Qwen3-Embedding-4B MRR 最高 **0.2296**；Qwen3-Embedding-8B Recall@20 最高 0.7070。
- RepoMap 在无截断 Recall 上不如顶级向量模型，但在 **BCY@8k（8K token 预算下黄金文件完整入窗比例）超过所有嵌入模型**——骨架上下文密度更高，不会被大体积无关文件挤爆窗口。
- 将向量排序与 RepoMap 拓扑排序用 RRF（k=60）融合：MRR **0.2296 → 0.2713**，Recall@20 → **0.7331**，trace2code Recall@20 达 **0.8795**。
- 拒答校准鸿沟：在反事实错配仓库上调阈值看似有效，迁移到真实「根因在外部依赖」的样本时仍会自信地召回无关业务模块，误导 Agent。
- 启示：**预检索种子 + Agent 探索 + 结构/向量融合**；同时产品上必须允许「知识库里没有依据」并展示证据，不能强答。

### 2.3 其他
- **GrepRAG（ISSTA '26，arXiv:2601.23254）**：在 CrossCodeEval / RepoEval_Updated 上，LLM 驱动的单轮 grep 检索优于 embedding / graph RAG 基线。注意这是代码补全任务，不能直接外推到开放式 Q&A，但方向一致。
- **CodexGraph / LocAgent / RepoGraph**：把仓库构图（文件/类/函数节点，contain/import/invoke/inherit 边），让 Agent 查图。多跳定位有优势，但 token 成本高（有报告 CodexGraph 在 SWE-bench Lite 平均约 10 万 token/任务，BM25 约 1.5 万），且查询生成可能循环。
- **小型 Coding Agent 研究（arXiv:2610.33958，2026）**：4–8B 小模型上图工具相对 grep 的深度优势并不稳定；工具效果高度依赖模型能力与工具描述。对 Smart Resume 意味着：用户可能配置 DeepSeek/小 Ollama 模型，**工具循环要设置轮数/超时上限，并准备无工具调用的降级路径**。
- **Claude Code 无持久索引实践**：受限于一次性任务、按需读取；「单次作业」场景零常态成本。但 Smart Resume 是「同一用户对同一仓库反复问」，预建 RepoMap/文件元数据/摘要可以摊销首次探索成本，更接近 Aider 的中间路线。

---

## 3. 开源项目清单（可借鉴点）

### 3.1 代码理解与检索
| 项目 | 类型 | 可借鉴 |
|---|---|---|
| Aider（`Aider-AI/aider`） | 编码 Agent + RepoMap | tree-sitter 符号抽取；文件依赖图排序；token 预算压缩；RepoMap 注入 |
| Claude Code（闭源，社区源码分析较多） | Agentic grep | 工具分层与控量：Glob（按 mtime）、Grep（files_with_matches/content/count + head_limit）、Read（行区间）；Explore 子 Agent 隔离搜索噪声 |
| Continue.dev | IDE 插件 + 代码库索引 | 本地/远程 embedding、代码库索引与检索配置；可参考其 ignore 规则 |
| Sourcegraph Cody / Zoekt | 代码搜索平台 | trigram 索引支撑大规模正则/子串；代码图；Agent 叠加检索 |
| DeepWiki / repomix / gitingest | 仓库 → 文档/提示 | 自动生成架构概览、模块说明、调用关系；可借「生成项目概览供面试讲述」 |
| ast-grep / tree-sitter / JavaParser | 结构解析 | Java 用 JavaParser（纯 Java、无 native 依赖）；多语言可用 tree-sitter 绑定；ast-grep 做结构化模式搜索 |
| Probe / CodeGraph / GitNexus | 结构检索/代码图谱（社区项目） | AST + 图查询 + MCP；可作为进阶参考，成熟度需自行验证 |
| OpenHands / SWE-agent | 仓库级 Agent | 工具接口设计、上下文管理与轨迹记录 |
| AgentScope Java 2.x | Agent Harness | 文件工具、Workspace、沙箱、子 Agent、上下文压缩（见第 4 节） |

### 3.2 商业产品实现（作为设计参照）
- **Cursor**：代码库切块 + 自研 embedding + 每仓库独立命名空间 + 冷热分层；Merkle 树增量索引（社区分析广泛引用）；语义检索与 Instant Grep 并存。
- **Windsurf**：Cascade + 专用检索子 Agent（Fast Context），说明「用子 Agent 做搜索、只回传结论」能减少主对话上下文污染。
- **Devin DeepWiki**：为仓库生成结构化 Wiki，把「项目是什么/怎么跑/核心模块」沉淀为可读文档，非常适合面试准备场景。

---

## 4. AgentScope Java 2.x 深度评估

### 4.1 能力事实（官方文档，2026-12）
- Maven：`io.agentscope:agentscope-harness`（自动带 `agentscope-core`）；模型是独立扩展模块，如 `agentscope-extensions-model-openai`（覆盖 OpenAI 兼容端点，含 DeepSeek、GLM、Kimi 等）、Ollama 扩展。JDK 17+。
- 版本：文档主推 2.0.4（2026-10 发布，新增 `AgentRun/RunControl`、请求级工具配置、OpenAI Responses API、per-run 工具隔离等）；官方 BOM 对齐 Spring Boot 4.0.x 线（此前评估记录为 4.0.4；当前项目是 Boot 4.2.0 + Spring AI 2.1.0，落地前必须核对兼容矩阵）。
- `HarnessAgent`：
  - Workspace：`AGENTS.md`、`MEMORY.md`、`skills/`、`subagents/`、`tools.json`（工具 allow/deny、MCP）。
  - 文件系统三种模式：本机 + shell（默认，`LocalFilesystemSpec`，含 `execute`）、共享存储（`RemoteFilesystemSpec`，Redis/JDBC Store，无 shell）、沙箱（`DockerFilesystemSpec` / K8s 等，容器内可执行 shell）。
  - 内置工具：`read_file`、`write_file`、`edit_file`、`grep_files`、`glob_files`、`list_files` + 可选 `execute`；支持 rooted 模式限制根目录、`tools.json` deny 掉 `execute`/写工具。
  - 多租户：`RuntimeContext(userId, sessionId)` 贯穿工作区路径、KV 命名空间、沙箱；`IsolationScope`：SESSION / USER / AGENT / GLOBAL。
  - 子 Agent：`SubagentDeclaration` / `workspace/subagents/*.md`，主 Agent 通过 `agent_spawn` 派发；子 Agent 可限定工具白名单，只回传结论。
  - 上下文压缩：工具结果过大截断并落盘、历史消息压缩等。
  - 流式：`call` / `streamEvents`（事件粒度包括文本增量、工具调用等）。
- RAG 生态：`agentscope-extensions-rag-simple` 或接外部知识库；2.1 阶段官方也主推「subagent grep/read + 自定义 `@Tool` 向量检索」的组合。

### 4.2 与当前项目的贴合度分析

| 维度 | 现状 / 需求 | AgentScope 方案 | 判断 |
|---|---|---|---|
| 模型配置 | 每用户在 `ai_configurations` 存 vendor/baseUrl/apiKey/modelName，按请求创建 `ChatModel` | 需把用户配置映射到 `OpenAIChatModel`/`OllamaChatModel` 等，每次 `builder.build()` 创建 Agent | 可做但有映射与维护成本；多用一套模型/消息格式 |
| 对话记忆 | Spring AI `JdbcChatMemoryRepository` + `spring_ai_chat_memory`；面试按轮 `conversationId` 隔离 | AgentScope 自有 session/state/MEMORY.md | 两套记忆容易分叉；需决定谁做唯一事实源 |
| 流式/协议 | SSE `message`/`done`/`error`，前端依赖；面试轮次、AI 回答、报告都走 `AiChatService` | `streamEvents` 事件模型不同 | 需写适配层；不适合直接替换主链路 |
| 安全 | 用户上传的是不可信代码压缩包 | 默认本机模式带 shell，危险；可用 rooted + deny execute，或 Docker 沙箱 | 本地模式可不给 shell；Docker 沙箱需挂 docker.sock，对自托管用户过重 |
| 依赖/版本 | Boot 4.2 + Spring AI 2.1，镜像为 Alpine JRE | 官方 BOM 对齐 Boot 4.0.x；引入新运行时与传递依赖 | 需 spike 验证；会增大镜像与排障面 |
| 能力增益 | 面试/简历场景是短对话、有限轮探索 | 子 Agent、沙箱、长时任务、上下文压缩、分布式状态 | 超出 v1 需求；等「深度研究/执行命令/多 Agent」时再引入 |
| 现成替代 | Spring AI 2.1 `ChatClient` 自带 `ToolCallingAdvisor`（`.call()` 与 `.stream()` 都支持自动多轮工具循环）、`@Tool`/`ToolCallback`、请求级 `.tools(...)` | 用 `AiChatService` 新增加工具调用路径即可实现只读探索 | **v1 推荐路径** |

### 4.3 建议（owner 已确认：v1 先用 Spring AI 工具，Phase 0 spike 后再定）
- **v1/v2：不引入 AgentScope**。在 Spring AI 2.1 上实现 `CodeResearchService`（只读工具 + 轮数/超时/结果上限），复用现有用户模型配置、对话记忆与 SSE；若用户模型不支持工具调用，降级为「预检索上下文注入」。
- **Phase 0 spike 再对比**：同一批样例（如 Smart Resume 自身 Java 仓库 + 一个 Python/TS 仓库 + 10 个多跳问答），分别跑 (A) Spring AI `@Tool` 循环、(B) AgentScope `HarnessAgent`（rooted、deny execute）测命中率、轮数、延迟、token、集成改动量。
- **何时值得上 AgentScope**：需要长时自主研究（生成完整项目分析报告/多轮追问）、子 Agent 并行检索多模块、需要沙箱执行测试或命令（例如让 Agent 跑 `mvn test` 验证理解）、或决定整体转向 Spring AI Alibaba 2.1.x（内核为 AgentScope）。届时把它放在接口 `CodeResearchService` 之后，或独立 sidecar，不替换 `AiChatService`。
- **红线**：无论用哪套，都不允许对用户上传仓库开放无约束 shell；本地模式必须 rooted + 工具 deny `execute`/写操作，子 Agent 只回传摘要与引用。

---

## 5. 对设计的直接输入

1. **混合检索顺序**：先零成本预置（RepoMap/项目概览 + 文件树/关键文件摘要），再按需工具探索；语义检索可选、用于「按意思找入口」。
2. **引用与证据**：工具返回必须带 `path:startLine-endLine`（文档带文件名+页/标题路径）；回答要求逐条引用；无证据时明确说不知道。
3. **工具控量**：grep 限制 `max_hits`、输出模式（files/content/count）、单行长度截断；read 必须支持行区间与字节上限；工具总结果预算和轮数上限；每个用户代码库隔离路径根。
4. **模型能力兜底**：DeepSeek/OpenAI 兼容通常支持工具调用；小参数 Ollama 模型可能不支持或调用不稳定 → 预检索降级模式。
5. **大仓分层**：小中仓库可加语义索引；大仓库只做元数据/RepoMap/词法索引 + Agentic 按需读取，避免一次性嵌入成本和时间。
6. **评估先行**：用真实仓库构造「黄金文件/黄金行」问题集，分别评测单路与混合，防止拍脑袋选型。

---

## 6. 来源（2026-12 访问；部分为社区整理，落地前复核）
- Aider Repository map：https://aider.chat/docs/repomap.html
- Claude Code / Boris Cherny 公开表述整理：https://claude-wiki.com/grep-over-rag.html ；https://www.huxiu.com/article/4871341.html ；https://cloud.tencent.com.cn/developer/article/2663036
- Agent Retrieval Bench 解读（NUS & PKU）：https://agifrontier.github.io/tutorials/agent-retrieval-bench-evaluating-repository-context-retrieval-for-coding-agents
- CodeRAG-Bench：https://code-rag-bench.github.io/ ；https://arxiv.org/pdf/2406.14497v1.pdf
- Retrieval-Augmented Code Generation Survey（arXiv:2510.04905）：https://arxiv.org/pdf/2510.04905
- CodexGraph / LocAgent / RepoGraph 相关整理：https://www.agents-report.net/codexgraph-llm-code-repository-graph-database ；https://arxiv.org/html/2610.33958v1
- Code RAG 工程实践（符号索引、混合检索、增量索引）：https://aiknowledge.cn/article/70065-代码库-rag跨仓库语义检索 ；https://alishangtian.com/ainews/article/user-973f93e68a
- AgentScope Java 文件系统：https://java.agentscope.io/v2/zh/docs/harness/filesystem.html ；工作区：https://java.agentscope.io/v2/zh/docs/harness/workspace.html
- AgentScope Java 快速开始/模型：https://java.agentscope.io/v2/zh/docs/quickstart ；https://java.agentscope.io/v2/zh/integration/model/openai
- AgentScope Java Release Notes（2.0.4）：https://java.agentscope.io/v2/zh/docs/others/release-notes
- AgentScope 2.0 Harness 解析：https://java.agentscope.io/v2/zh/blogs/agentscope-v2-explained
- AgentScope「从 RAG 到多路检索」：https://developer.aliyun.com/article/1744687
- Spring AI 工具调用（2.1 ToolCallingAdvisor / ToolCallingManager）：https://java2ai.com/docs/frameworks/agent-framework/tutorials/tools ；https://docs.springframework.org.cn/spring-ai/reference/api/tools.html
