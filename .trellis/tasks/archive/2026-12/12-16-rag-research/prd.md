# RAG 方案调研：文档与代码知识库

## 背景
owner 计划在 Smart Resume 中新增 RAG 能力：用户上传文档与代码仓库，在「简历优化对话」与「模拟面试」场景中指定知识库，让 AI 基于真实材料提炼简历亮点、生成更有依据的表达，并在面试中围绕项目细节追问/回答。文档类 RAG 开源方案成熟，代码类 RAG 在切分、仓库规模、上传处理、实时理解方式（是否需要 Agent 式 grep、是否集成 AgentScope）上需要仔细研究。

本次只做调研与方案设计，不实现代码、不改依赖与数据库。

## 目标
- 调研文档 RAG 与代码 RAG 的开源项目、论文/基准与工程实践（GitHub 及其他平台）。
- 结合当前项目（Spring Boot 4.2 + Spring AI 2.1 + PostgreSQL + 多用户 + Docker Compose 自托管）评估可行架构。
- 明确大代码仓库上传/索引的风险、限制与分层处理策略。
- 评估「预建索引（向量/符号/RepoMap）」与「对话中 Agent 实时 grep/read」的组合方式，以及 AgentScope Java 的集成成本与时机。
- 给出分阶段路线、数据模型/接口/提示词契约草案、验证方法与待 owner 确认的问题。

## 非目标
- 不实现 RAG、不修改 pom/数据库/前端、不引入 pgvector 或 AgentScope 依赖。
- 不做最终框架选型拍板（需要 Phase 0 spike 用样例数据验证）。

## 交付物
- `research/external-code-rag-survey.md`：代码 RAG 外部方案、开源项目、基准证据与 AgentScope 评估。
- `research/document-rag-research.md`：文档 RAG 开源生态、解析/切分/检索方案与嵌入配置约束。
- `research/smart-resume-rag-design.md`：面向本项目的架构、数据模型、上传与索引治理、工具与提示词、产品交互、分期与风险。
- 在对话中向 owner 汇报核心结论与待确认问题。

## Owner 已确认决策（2026-12-16）
1. 知识库暂不支持 GitHub URL 导入，只做本地上传（文档 / 代码压缩包）。
2. Embedding 配置放在 AI 配置中；前端 AI 配置弹窗新增「对话」「Embedding」两个切换控件，控件下方即对应配置表单；对话模型与 Embedding 模型可以不同。
3. 接受「无向量降级」：未配置 Embedding 时文档/代码知识库走关键词/只读工具模式，不阻塞使用。
4. 同意将 PostgreSQL 镜像更换为带 pgvector 的镜像（`pgvector/pgvector:pg17` 或等价镜像），并处理迁移/备份/更新脚本。
5. PDF 文件使用 MinerU 转成 Markdown 后再做文档切分（MinerU 作为独立解析 sidecar 服务接入）。
6. AgentScope 按「先 Spring AI 原生工具循环，Phase 0 spike 后再决定是否引入」推进。
7. 代码语言优先级按调研建议：Java 优先（JavaParser 精确符号切分），同时支持 Python/JS/TS 常见项目（启发式伪符号切分），其余语言用通用行窗切分。
8. 代码允许发送给云端模型（保留隐私提示与敏感文件过滤，不做硬性本地限制）。
9. 选中知识库不等于每轮都检索：知识库选择只确定「可用范围」，是否检索/调用工具按轮次按需触发（例如面试只有部分轮次涉及项目代码时才检索）。

## Owner 补充确认（2026-12-16 18:27）
10. 数据库（PostgreSQL + pgvector）与 MinerU 都支持配置使用外部服务，但默认都使用 Compose 内置服务；MinerU 默认 CPU 模式，设备模式（CPU/GPU）可配置。
11. `AUTO` 触发策略使用「轻量 LLM 分类」；面试中的「项目深挖」：要么用户主动提起自己项目细节，要么简历中反映了项目细节、面试官据此提问，一般持续约 4 轮；面试官不仅基于实际项目文档/代码信息提问，还可以继续深挖或对候选人的方案进行反问/质疑，以提高面试质量。
12. 上传限额：压缩包 ≤ 300MB、解压后 ≤ 800MB、文件数 ≤ 2 万个；单用户最多 20 个知识库。
13. 无向量降级时，文档词法检索使用 PostgreSQL `pg_trgm`。
14. PDF 经 MinerU 解析失败时，使用 PDFBox 兜底，并标记为降级解析。


