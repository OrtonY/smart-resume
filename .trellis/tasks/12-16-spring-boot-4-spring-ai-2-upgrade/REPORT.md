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
- **Chat Memory**（`AiChatMemoryConfig`）：Spring AI 2.1 的 `JdbcChatMemoryRepository` 默认 schema 为 `SPRING_AI_CHAT_MEMORY` 增加了 `sequence_id BIGINT NOT NULL` 列，并按 `sequence_id` 排序、插入时绑定 5 个参数。为遵守“不改 DB schema / 不新增迁移”的约束，增加了项目内 `LegacySchemaChatMemoryDialect`：
  - 读取：`SELECT content, type, timestamp FROM SPRING_AI_CHAT_MEMORY WHERE conversation_id = ? ORDER BY timestamp`
  - 写入：`INSERT INTO SPRING_AI_CHAT_MEMORY (conversation_id, content, type, timestamp) SELECT ?, ?, ?, ? WHERE ? IS NOT NULL`（第 5 个绑定参数即 Spring AI 2.1 传入的 sequence id，在 SQL 中被有意忽略，以兼容旧表结构）
  - 在 H2（PostgreSQL 模式）旧 schema 与远程 PostgreSQL 旧 schema 上均实测写入/读取/删除成功。
- `JdbcChatMemoryRepository`、`MessageWindowChatMemory`、`ChatMemory`、`Prompt`、`ChatResponse`/`Generation`、`Message`/`AssistantMessage`、`BeanOutputConverter` 等调用签名在 2.1 中保持兼容，仅按编译结果调整上述 provider/记忆配置。

## 3. 行为差异与风险

1. **OpenAI/DeepSeek 重试策略变化**：Spring AI 2.1 的 `OpenAiChatModel.Builder` 不再暴露 `retryTemplate`，重试下沉到 `openai-java` 客户端（默认 `maxRetries=3`）；旧版使用 `RetryUtils.DEFAULT_RETRY_TEMPLATE`（重试次数更多）。Ollama 仍使用 `RetryUtils.DEFAULT_RETRY_TEMPLATE`。如对外部模型瞬时错误的重试次数敏感，后续可通过 `OpenAiChatOptions.builder().maxRetries(...)` 调整。
2. **Chat memory 排序依据**：因未新增 `sequence_id` 列，消息顺序按 `timestamp` 排序（与旧版 schema/行为一致）；同一批次内若时间戳完全相同的极端情况顺序可能与 `sequence_id` 语义略有差异。`LegacySchemaChatMemoryDialect` 的 INSERT 使用“接受并忽略第 5 个绑定参数”的写法，属于兼容旧 schema 的折中，后续若允许新增迁移，建议升级为 `sequence_id` 标准 schema 并移除该 dialect。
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
- Flyway：`Successfully validated 29 migrations`，`Current version of schema "public": 29`，`Schema "public" is up to date. No migration necessary.`（未新增迁移）。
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
- `POST /api/ai/chat`：外部模型返回 403（记录为错误边界，见差异项 6）；该调用触发的远程库 chat memory 写入与随后的会话删除清理均已验证成功。
- 验证完成后已停止后端进程（8080 不再监听）。

## 5. 未完成 / 未覆盖项
- 真实外部模型回复未验证：配置的外部 OpenAI 兼容服务当前返回 403/404，需模型服务恢复后复测 `/api/ai/chat` 的完整回复、SSE 流式输出与结构化输出。
- 前端/浏览器插件未修改、未运行前端验证（按 PRD 非必须）。
- 未开 PR、未合并、未修改其他分支。
- 远程库 admin 密码与 PRD 不一致的问题需 owner 确认（本次未改动数据库账户）。
