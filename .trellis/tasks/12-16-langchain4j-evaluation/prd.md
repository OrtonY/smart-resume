# LangChain4j 评估：是否比 AgentScope 更适合本项目

## 背景
owner 认为 LangChain4j 可能比 AgentScope 更好，要求起一个任务研究 LangChain4j。背景：正在升级后端到 Spring Boot 4.2 + Spring AI 2.1；未来计划新增 RAG（上传文档/代码优化简历）。

## 目标
- 调研 LangChain4j 现状（版本、社区、Spring Boot 4 支持、RAG/Agent 能力、Jackson 兼容性）。
- 与 Spring AI 2.1、AgentScope Java 2.x 对比，给出对当前项目的建议（是否/何时切换、如何验证）。

## 非目标
- 不改代码、不改依赖、不中断正在进行的 Spring Boot/Spring AI 升级。

## 交付物
- `research/langchain4j-evaluation.md`
- 在聊天中向 owner 汇报结论。
