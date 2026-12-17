# RAG MVP 验证记录（2026-12-16）

## 环境
- 后端：本地 `mvn spring-boot:run`（JDK 21，临时端口 18080），数据库指向 `backend/src/main/resources/.env` 配置的 PostgreSQL 17.6。
- Ollama：`http://192.168.5.36:11434`，模型 `qwen3-embedding:0.6b`（验证前该机未安装此模型，已通过 `/api/pull` 拉取）。
- 迁移：Flyway 30 → 31 成功；`vector 0.8.0`、`pg_trgm 1.6` 已启用；`knowledge_chunks.embedding` 为无 typmod 的 `vector`。

## 自动测试
- 后端：`mvn -q test` 全量通过（exit 0），包含新增 8 个测试类及原有用例。
- 前端：`npm run build`（exit 0）、`npm run lint`（exit 0）。

## 真实 Embedding
- `/api/embed` 单条：HTTP 200，维度 1024。
- 批量 16 条预热后：HTTP 200，16 vectors，维度 1024，约 1.66s。

## 代码知识库
- 通过 `POST /api/ai/configuration/embedding` 写入 admin（user id 1）的 Embedding 配置：vendor=Ollama，baseUrl=http://192.168.5.36:11434，model=qwen3-embedding:0.6b，dimensions=1024。原对话配置（DeepSeek / deepseek-flash）保持不变。
- 创建 CODE 知识库 `smart-resume 代码库（RAG 验证）`（id `f80ad4d7-ee9f-43e2-84c4-c9f76e83b945`）。
- 上传由当前 smart-resume 源码目录打包的 zip（约 0.64MB，424 个可索引文件，不含 .git/node_modules/target 等）。
- 任务 `ca0122e5-45e0-44c4-bc33-14aaed4bd832` 完成：status=READY，indexMode=FULL，文件 424，chunks 3811，embedded 3811（全部 1024 维），embeddingModel=qwen3-embedding:0.6b，耗时约 15 分钟（家用/局域网 Ollama 批量 16）。
- 检索示例（中文查询）：命中 `KnowledgeChatService.prepare` → `.../KnowledgeChatService.java:33-87`；`KnowledgeIngestionService.embedChunks` → `.../KnowledgeIngestionService.java:382-457`；OpenAI Embedding 实现定位到 `EmbeddingGateway.embedWithOpenAi`。
- 移除 Embedding 配置后同一查询仍命中（LEXICAL_ONLY / pg_trgm）；随后恢复 Embedding 配置。

## 文档知识库
- 创建 DOCUMENT 知识库 `RAG 文档知识库验证`（id `cca0be81-68a5-4698-a241-963cd93e7937`），上传中文 Markdown 测试文档。
- 任务完成：READY / FULL，2 chunks / 2 embedded；查询「缓存淘汰策略是什么？」命中标题「智慧简历知识库测试文档 > 缓存设计」。
- `POST /{id}/reindex` 对文档知识库验证通过（REINDEX/SUCCESS，2 chunks）。
- 创建并删除临时知识库验证 DELETE 成功，随后 GET 返回 404。

## 简历对话
- `POST /api/ai/chat`，knowledgeMode=FORCE：真实 DeepSeek 回答引用 `[S1]`，并说明 `KnowledgeChatService.prepare` 的实现细节。
- `POST /api/ai/chat/stream`，knowledgeMode=FORCE：SSE 依次含 `message`…`suggestion` → `sources` → `done`，`sources` 的 content 为 `{used:true,sources:[...]}`，含 `smart-resume/backend/src/main/java/.../KnowledgeChatService.java:33-87`。
- `POST /api/ai/chat/stream`，knowledgeMode=AUTO：轻量分类器判定 useKnowledge=true，返回 6 条 sources；无 error 事件。

## 清理
- 已停止临时后端进程（端口 18080 已释放）。
- 验证知识库、Embedding 配置与对话记录保留在 dev 数据库中。测试用 token/zip 等文件位于 `backend/target/`（gitignored）。

## AI 配置优化跟进（2026-12-17）
- `GET /api/ai/configuration` 现在返回当前用户真实的 `apiKey` 与 `embeddingApiKey`（不再脱敏）；对应 DTO 字段与单测已更新（`AiConfigurationEmbeddingTest`）。
- 运行时验证（临时端口 18080，已停止）：admin 登录后 GET 返回 chat `apiKey` 非空（长度 35，未打印明文），`embeddingVendor=Ollama`、`embeddingApiKey` 为空（Ollama 无需密钥）。
- 使用 GET 返回的字段直接调用 `POST /api/ai/models`：对话配置（DeepSeek）返回 2 个模型并包含 `deepseek-flash`；Embedding 配置（Ollama）返回 6 个模型并包含 `qwen3-embedding:0.6b`。
- 前端：对话与 Embedding 表单均用返回的 API key 回填，输入框改为明文 `Input`（不再使用密码掩码）；两个表单同时挂载（tab 切换不丢值）；Embedding 表单新增「获取模型」按钮；移除顶部状态 Alert 与「清除 Embedding」按钮及相关 i18n/CSS；模型名留空保存仍可停用 Embedding。
- 验证通过：`npm run build`、`npm run lint`、后端全量 `mvn -q test`（185 tests, 0 failures, 0 errors）。

## PRD 第 10 点补全验证（2026-12-17）
- 后端全量：`mvn -q test` 通过（192 tests, 0 failures, 0 errors；新增 DocumentParsingServiceMineruTest 3 项、RagDatabasePreflightConfigTest 4 项）。
- 最终 .env 驱动方案（2026-12-17 后续，删除全部 override 文件与 COMPOSE_FILE 要求）：`.env` 新增 `MINERU_DEVICE_MODE=cpu` 与自动计算的 `COMPOSE_PROFILES` 行；服务静态 profile 为 database=`db-internal`、mineru=`cpu`、mineru-gpu=`cuda`。`docker compose config --services` 验证矩阵：默认（root .env）=database/mineru/backend/frontend/nginx；`MINERU_DEVICE_MODE=cuda`=database/mineru-gpu/backend/frontend/nginx（设备 cuda 且 gpus all）；外部 DB URL=无 database；外部 MinerU URL=无 mineru/cpu/gpu；两者都外部=仅 backend/frontend/nginx；外部 DB + cuda=无 database 且有 mineru-gpu。旧 `.env`（无 COMPOSE_PROFILES）默认不再正常，已把两行补到本地根 `.env` 并在 .env.example/文档注明升级需补行。
- `docker compose config` 验证了嵌套默认值：不设 SMART_RESUME_DB_URL 时 backend 使用 `jdbc:postgresql://database:5432/<DB_NAME>`，设置后使用外部 URL/USER/PASSWORD。
- update.sh：`bash -n` 通过；Git Bash harness 验证在默认 .env 下判定内部数据库、在环境变量传入 `SMART_RESUME_DB_URL` 时 `dc config --services` 自动排除 database 从而判定外部模式（profile 方案生效）。外部模式跳过容器/卷校验与 pg_dump/psql 连接串逻辑已实现（Docker daemon 在本机不可用，未做真实容器的 update/restore 端到端执行）。
- 真实后端运行时（临时端口 18080，已停止）：新 Flyway 预检通过并正常启动；启动时显式 `SMART_RESUME_MINERU_BASE_URL=http://127.0.0.1:19000` 指向本地外部 MinerU stub，上传 PDF 文档后任务 READY/FULL（1 chunk 已嵌入），文档状态 READY，stub 日志确认收到 `POST /file_parse` 且 multipart 含 `files`、`return_md`、`backend=pipeline`；验证知识库已删除。
- 说明：本机 Docker daemon 未运行，未实际拉取/构建 MinerU/PyTorch 镜像或运行 MinerU 容器/GPU；Dockerfile 依赖的 PyPI `mineru[core]==3.4.5` 已确认存在。
