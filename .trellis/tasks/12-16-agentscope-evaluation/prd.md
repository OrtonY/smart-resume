# 后端 AI 框架选型评估：是否切换到 AgentScope

## 背景
owner 计划升级后端版本，并认为 Spring AI Alibaba 的维护不如 AgentScope；后续打算新增 RAG 功能（用户上传文档，包括但不限于文档与代码；代码可能需要额外处理），用于优化简历、提炼亮点、提高面试通过率。RAG 支持不是当前任务的方向，本次只做评估。

## 目标
- 审计当前 backend 的 AI 技术栈与实际用到的框架能力。
- 对比 Spring AI / Spring AI Alibaba / AgentScope（Java 与 Python）现状、维护活跃度、版本对齐与能力（含 RAG 与代码理解方向）。
- 给出是否切换、何时切换、如何升级的明确建议与风险清单。

## 非目标
- 不实现 RAG、不迁移代码、不改依赖版本。

## 交付物
- `research/agentscope-evaluation.md`：评估报告与建议。
- 在聊天中向 owner 汇报结论。
