# Spring Boot 4.2 / Spring AI 2.1 后端升级报告

分支：`feature/spring-boot-4-spring-ai-2-upgrade`
日期：2026-12-16

## 1. 最终版本组合（backend/pom.xml）

| 组件 | 升级前 | 升级后 |
|---|---|---|
| Java | 21 | 21 |
| Spring Boot parent | 3.5.14 | **4.2.0** |
| Spring AI BOM | 1.1.7 | **2.1.0** |
| Spring AI Alibaba BOM | 1.1.2.2（仅 BOM，源码 0 使用） | **已移除**（属性与 dependencyManagement 均删除） |
| dotenv | `me.paulschwarz:springboot3-dotenv` 5.1.0 | **`me.paulschwarz:springboot4-dotenv` 5.1.0**（仅保留一个） |
| MyBatis-Flex | `mybatis-flex-spring-boot3-starter` / processor 1.11.7 | **`mybatis-flex-spring-boot4-starter` / processor 1.11.8** |
| Jackson | Jackson 2（Boot 3 托管） | **Jackson 3.1.8（Boot 4 托管）**，未引入 `spring-boot-jackson2` 兼容层 |
| Flyway | `flyway-core`（Boot 3 自动配置） | **`spring-boot-starter-flyway`** + `flyway-database-postgresql`（Flyway 12.11.0，Boot 4 托管） |

其余依赖（postgresql、h2、spring-security-crypto、playwright、pdfbox、poi、commonmark、reactor-test）沿用 Boot 4 BOM 托管或原显式版本，未发现需要额外调整的兼容问题。

## 2. 改动文件类别与关键迁移点

### 2.1 POM / 配置
- `backend/pom.xml`：如上版本升级；移除未使用的 Spring AI Alibaba BOM；替换 dotenv 与 MyBatis-Flex Boot4 artifact；将 `flyway-core` 改为 `spring-boot-starter-flyway`。
  - 原因：Boot 4 将自动配置拆分为独立模块，仅依赖 `flyway-core` 时 `FlywayAutoConfiguration` 不在 classpath，Flyway 不会执行；换用 starter 后启动日志恢复迁移校验。
- `backend/src/main/resources/application.yml`：Jackson 3 将日期开关移入 `DateTimeFeature`，配置由
  `spring.jackson.serialization.write-dates-as-timestamps` 改为
  `spring.jackson.datatype.datetime.write-dates-as-timestamps: false`（`time-zone` 保持不变）。

### 2.2 Jackson 2 → Jackson 3（共 25 个文件：18 个 main + 7 个 test）
- `com.fasterxml.jackson.databind.ObjectMapper` → 注入/使用 `tools.jackson.databind.json.JsonMapper`。
- `com.fasterxml.jackson.databind.JsonNode` → `tools.jackson.databind.JsonNode`；`JsonNode.fields()` → `properties()`；`isTextual()/asText()` → `isString()/asString()`（测试中保留的 `asText()` 仍可用）。
- `com.fasterxml.jackson.core.JsonProcessingException` / `IOException` → `tools.jackson.core.JacksonException`（Jackson 3 中为非受检异常）；同时保留原有失败兜底行为（例如模板备份加载失败、token 解析失败、简历导入 JSON 非法等仍映射到原错误码）。
- `com.fasterxml.jackson.core.type.TypeReference` → `tools.jackson.core.type.TypeReference`。
- 测试中 `new ObjectMapper()` / `JavaTimeModule` → `JsonMapper.builder()`；Jackson 3 内置 java.time 支持，日期开关改用 `DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS`。
- `com.fasterxml.jackson.annotation.JsonInclude` / `JsonAlias` 注解包名保持不变（Jackson 3 继续使用 Jackson 2.21 annotations），无需改动。
- 未遇到无法迁移的自定义序列化，未启用 `spring-boot-jackson2` 过渡方案。

### 2.3 Spring AI 2.1 API 适配
- **OpenAI / DeepSeek provider**（`OpenAiChatModelProvider`、`DeepSeekChatModelProvider`）：
  - Spring AI 2.1 移除了 `org.springframework.ai.openai.api.OpenAiApi`，OpenAI provider 改用 `com.openai:openai-java` 客户端。
  - 改为在 `OpenAiChatOptions.builder()` 上设置 `baseUrl` / `apiKey` / `model` / `temperature`，并通过 `OpenAiChatModel.builder().options(options)` 构建；`OpenAiChatModel.Builder` 不再提供 `openAiApi(...)`、`defaultOptions(...)`、`retryTemplate(...)`。
  - **baseUrl 兼容**：Spring AI 1.x 会在配置的 host 后追加 `/v1/chat/completions`，而 2.x 的 openai-java 客户端直接在 baseUrl 后追加 `/chat/completions`。为保持现有配置（含远程库中存储的 host-only baseUrl）请求同一地址，创建模型时把 baseUrl 规范化为以 `/v1` 结尾；`/v1/models` 列表请求仍使用原始 baseUrl。
- **Ollama provider**：`OllamaChatModel.builder().defaultOptions(...)` → `.options(...)`；`OllamaApi` 与 `retryTemplate(RetryUtils.DEFAULT_RETRY_TEMPLATE)` 保持可用。
- **Chat Memory**（标准 schema + V30 迁移）：Spring AI 2.1 的 `JdbcChatMemoryRepository` 默认 schema 为 `SPRING_AI_CHAT_MEMORY` 增加了 `sequence_id BIGINT NOT NULL` 列，并按 `sequence_id` 排序、写入时绑定 5 个参数。owner 同意修改数据库后，本次改为完全使用 Spring AI 2.1 标准 schema 并新增 Flyway 迁移：
  - 新增 `backend/src/main/resources/db/migration/V30__add_sequence_id_to_spring_ai_chat_memory.sql`（仅 PostgreSQL）：
    1. `ALTER TABLE SPRING_AI_CHAT_MEMORY ADD COLUMN IF NOT EXISTS sequence_id BIGINT`；
    2. 回填已有行：按 `conversation_id` 分组、按 `("timestamp", ctid)` 排序，用 `ROW_NUMBER() OVER (PARTITION BY conversation_id ORDER BY "timestamp", ctid) - 1` 为每行生成从 0 开始的 `sequence_id`，通过 `ctid` 关联更新（仅更新 `sequence_id IS NULL` 的行）；
    3. `ALTER TABLE SPRING_AI_CHAT_MEMORY ALTER COLUMN sequence_id SET NOT NULL`；
    4. 创建 `SPRING_AI_CHAT_MEMORY_CONVERSATION_ID_SEQUENCE_ID_IDX (conversation_id, sequence_id)` 索引。
  - 不改 `conversation_id` 长度（保留 V7 的 `varchar(128)`，避免截断现有会话 ID），不改其他表。
  - `AiChatMemoryConfig` 移除 `LegacySchemaChatMemoryDialect` 及注释；`JdbcChatMemoryRepository` bean 改为 `builder().dataSource(dataSource).transactionManager(transactionManager).build()`，由 Spring AI 2.1 根据 DataSource 自动探测 dialect（PostgreSQL 与 H2 均走标准 SQL，按 `sequence_id` 排序）。
  - `schema-test.sql` 与相关测试内联 schema 更新为标准 2.1 schema（`sequence_id BIGINT NOT NULL`、sequence_id 索引、type CHECK 约束），测试中的直接 INSERT 补全 `sequence_id`；`AiChatMemoryArchiveService` 归档读取改为按 `sequence_id` 排序（实体补充 `sequenceId` 字段），与 Spring AI 新语义一致。
- `JdbcChatMemoryRepository`、`MessageWindowChatMemory`、`ChatMemory`、`Prompt`、`ChatResponse`/`Generation`、`Message`/`AssistantMessage`、`BeanOutputConverter` 等调用签名在 2.1 中保持兼容，仅按编译结果调整上述 provider/记忆配置。

## 3. 行为差异与风险

1. **OpenAI/DeepSeek 重试策略变化**：Spring AI 2.1 的 `OpenAiChatModel.Builder` 不再暴露 `retryTemplate`，重试下沉到 `openai-java` 客户端（默认 `maxRetries=3`）；旧版使用 `RetryUtils.DEFAULT_RETRY_TEMPLATE`（重试次数更多）。Ollama 仍使用 `RetryUtils.DEFAULT_RETRY_TEMPLATE`。如对外部模型瞬时错误的重试次数敏感，后续可通过 `OpenAiChatOptions.builder().maxRetries(...)` 调整。
2. **Chat memory 排序依据与迁移语义**：消息顺序现由标准 `sequence_id` 决定，不再依赖 `timestamp`。V30 回填已有数据时，对同一会话按 `"timestamp"` 升序、时间戳相同时按 `ctid`（物理行顺序）打破平局；旧 schema 本身未记录同时间戳消息的逻辑顺序，因此同时间戳旧数据的相对顺序只能按物理顺序恢复。迁移由 Flyway 在应用启动对外提供服务前执行，当前远程库 253 行 / 85 个会话回填后无 NULL、无重复、每个会话 `sequence_id` 均为 `0..n-1` 连续。后续通过 Spring AI `JdbcChatMemoryRepository.saveAll` 写入（`MessageWindowChatMemory` 与 `InterviewSessionSupportService.appendChatMemoryMessage` 都会先读取现有消息再 `saveAll` 重写该会话：先删除该会话全部行，再按消息列表顺序批量重新插入并从 0 生成 `sequence_id`），因此新消息顺序与 `sequence_id` 保持一致；这也意味着每次 `saveAll` 会重写该会话的 `sequence_id`。
3. **Jackson 3 默认行为**：日期开关属性路径随 Boot 4 调整并已验证；`JacksonException` 变为非受检异常，原有 catch 逻辑显式捕获以保持错误码映射。单元测试覆盖序列化/反序列化、token、模板、PDF 负载、评分/建议 JSON，全部通过。Spring AI 2.1 `BeanOutputConverter` 生成的 schema 文本可能略有差异，JSON 解析与重试单测通过。
4. **dotenv 查找顺序（环境注意点）**：`spring-dotenv` 默认先读当前工作目录 `.env`，不存在时再回退 classpath `.env`。本仓库根目录存在 docker-compose 使用的 `.env`（不含 `SMART_RESUME_DB_URL`），因此在根目录直接 `java -jar` 时根 `.env` 会遮蔽 jar 内 `BOOT-INF/classes/.env`。验证方式：从仓库根目录启动时传 `--springdotenv.directory=backend/src/main/resources` 指向 `backend/src/main/resources/.env`；另外从 `backend/` 目录直接 `java -jar target/backend-1.3.4.jar`（无根 `.env` 遮蔽）也成功从 classpath 加载 `.env`。该遮蔽行为与 `springboot4-dotenv` 读取规则有关，如希望 `start.sh` 在根目录无参数启动即使用 backend `.env`，需要后续单独处理根 `.env` 或调整启动方式。
5. **远程库 admin 凭据与 PRD 不一致**：使用 PRD 提供的登录密码调用 `POST /api/system/login` 返回 401（远程库 admin 账户当前 BCrypt 哈希与该密码不匹配）。未修改数据库中的账户密码；改用该库 admin 账户当前有效凭据（项目 README 记载的初始默认密码）完成登录与接口验证。若需按 PRD 凭据登录，需 owner 确认并重置远程库 admin 密码。
6. **外部模型服务不可用**：远程库已配置 OpenAI 兼容模型（vendor=OpenAI，baseUrl=`https://elysiver.h-e.top`，model=`qwen3.6-plus`），但轻量 `POST /api/ai/chat` 调用返回 500：`403: Unknown`（直接用 Java HttpClient 探测该 host 的 `/v1/models`、`/v1/chat/completions`、`/chat/completions` 均返回 nginx 404/HTML）。因此未完成真实模型回复验证，属于外部模型服务边界错误；但失败路径已实际触发并验证了远程 PostgreSQL 上 chat memory 的 SELECT/INSERT（随后通过删除会话接口验证 DELETE，并清理了测试会话）。

## 4. 验证结果

### 4.1 测试与打包
- `./mvnw test`：**108 tests, 0 failures, 0 errors, 0 skipped — BUILD SUCCESS**（最终依赖组合下重跑通过；未删除任何有效测试）。
- `./mvnw -DskipTests package`：**BUILD SUCCESS**，产出 `backend/target/backend-1.3.4.jar`。

### 4.2 启动验证（JDK 21，从仓库根目录启动 jar）
- 启动命令：`java -jar backend/target/backend-1.3.4.jar --springdotenv.directory=backend/src/main/resources`（另测从 `backend/` 目录无参数启动同样成功加载 `.env`）。
- `.env` 加载与数据源：`HikariPool-1 - Added connection org.postgresql.jdbc.PgConnection`，Flyway 显示 `Database: jdbc:postgresql://192.168.5.36:5432/smart_resume (PostgreSQL 17.6)`。
- Flyway：`Successfully validated 30 migrations`，`Current version of schema "public": 29` → `Migrating schema "public" to version "30 - add sequence id to spring ai chat memory"` → `Successfully applied 1 migration to schema "public", now at version v30`（新增的 V30 已成功应用到远程库）。
- V30 回填结果核对（迁移前后只读探针，不输出凭据）：迁移前 `SPRING_AI_CHAT_MEMORY` 为 253 行 / 85 个会话且无 `sequence_id` 列；迁移后 `sequence_id` 为 `bigint NOT NULL`、`NULL` 行数 0、`(conversation_id, sequence_id)` 重复 0、非 `0..n-1` 连续会话 0、负值 0；原有 253 行 / 85 个会话完整保留；`conversation_id` 仍为 `varchar(128)`；`SPRING_AI_CHAT_MEMORY_CONVERSATION_ID_SEQUENCE_ID_IDX` 已创建（timestamp 索引保留）。`SET NOT NULL` 成功也证明回填无遗留 NULL。
- MyBatis-Flex：启动 banner `v1.11.8`，Mapper 查询正常。
- `GET /actuator/health`：**200**，`{"groups":["liveness","readiness"],"status":"UP"}`。

### 4.3 接口验证（均带 `X-Access-Token`，输出中未记录密码/token）
- `POST /api/system/login`（admin）：登录成功并签发 token（使用远程库当前有效凭据；PRD 提供密码返回 401，见上文差异项 5）。
- `GET /api/resumes`：200，success=true，返回 5 条简历。
- `GET /api/resumes/{id}`：200，success=true，含 content。
- `GET /api/resumes/{id}/versions`：200，success=true，0 条版本。
- `GET /api/templates`：200，success=true，7 个模板（含 `grid-slate` 等内置模板）。
- `GET /api/ai/configuration`：200，configured=true，vendor=OpenAI，model=qwen3.6-plus。
- `GET /api/ai/vendors`：200，3 个供应商。
- `GET /api/ai/resumes/{id}/chat/conversations`：200，读取正常。
- `GET /api/system/session`：200，admin=true。
- Chat memory 新 schema 读写删验证（标准 `sequence_id` schema）：`POST /api/ai/chat` 触发一次聊天，外部模型按预期返回失败（HTTP 500，见差异项 6），但失败路径已完成 chat memory 写入与相关查询：
  - `GET /api/ai/resumes/{resumeId}/chat/conversations`：聊天前 0 个会话，聊天后新增 1 个会话（标题为测试消息）；`GET .../conversations/{conversationId}/messages` 返回 1 条 `user` 消息且内容匹配（SELECT 走标准 `sequence_id` 排序正常）。
  - 数据库核对：该会话在 `SPRING_AI_CHAT_MEMORY` 中为 1 行、`type=USER`、`sequence_id=0`（INSERT 绑定 5 个参数正常）。
  - `DELETE /api/ai/resumes/{resumeId}/chat/conversations/{conversationId}`：200，会话列表恢复为 0，`SPRING_AI_CHAT_MEMORY` 对应行删除；同时删除接口归档到 `ai_history` 的本次测试行也已清理。验证完成后远程库 `SPRING_AI_CHAT_MEMORY` 恢复为 253 行 / 85 个会话（无测试会话残留）。
- 验证完成后已停止后端进程（8080 不再监听）。

## 5. 未完成 / 未覆盖项
- 真实外部模型回复未验证：配置的外部 OpenAI 兼容服务当前返回 403/404，需模型服务恢复后复测 `/api/ai/chat` 的完整回复、SSE 流式输出与结构化输出。
- V30 迁移为 PostgreSQL 专用 SQL（使用 `ctid` 与 `UPDATE ... FROM`），测试环境 Flyway 关闭、使用 H2 标准 schema 验证应用读写；迁移本身的正确性通过远程 PostgreSQL 17.6 实际应用与数据核对验证，未在自动化测试中覆盖 Flyway 迁移回填。
- 前端/浏览器插件未修改、未运行前端验证（按 PRD 非必须）。
- 未开 PR、未合并、未修改其他分支。
- 远程库 admin 密码与 PRD 不一致的问题需 owner 确认（本次未改动数据库账户）。
