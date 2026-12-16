# 后端升级：Spring Boot 4.2 + Spring AI 2.1（移除未用的 Spring AI Alibaba BOM）

## 背景
owner 计划升级后端版本。此前评估（`12-16-agentscope-evaluation`）结论：
- 当前 `backend/`：Java 21、Spring Boot 3.5.14、Spring AI 1.1.7、Spring AI Alibaba BOM 1.1.2.2（**源码 0 处使用**，仅 dependencyManagement）。
- AI 层只使用 Spring AI 核心（OpenAiChatModel/OllamaChatModel/JdbcChatMemoryRepository/BeanOutputConverter/Prompt 等）+ 自研 prompt 封装；无工具调用、无 RAG。
- 本次只做版本升级与验证，不切 AgentScope、不实现 RAG。

## 目标
1. 升级到互相匹配的版本：Spring Boot **4.2.0** + Spring AI **2.1.0**（Spring AI 2.1.0 GA 基于 Spring Boot 4.2；Boot 4 要求 Java 17+，项目 Java 21 满足）。
2. 移除未使用的 `spring-ai-alibaba-bom`（1.1.2.2）及 `spring-ai-alibaba.version` 属性。
3. 适配 Boot 4 / Spring AI 2.1 的破坏性变化（Jackson 3、dotenv、MyBatis-Flex Boot4 starter、Spring AI API 变化）。
4. 保持现有 API 契约、业务行为与数据库 schema 不变（不新增迁移）。

## 已知迁移点（代码审计 + 公开资料，落地时以编译/运行结果为准）
1. **Jackson 2 → Jackson 3**：Boot 4 与 Spring AI 2.1 默认 Jackson 3（`tools.jackson.*`），自动配置 `JsonMapper` bean（不再是 `com.fasterxml.jackson.databind.ObjectMapper`）。当前 25 个 Java 文件使用 Jackson 2（`ObjectMapper`×22、`JsonProcessingException`×11、`JsonNode`、`TypeReference`、`JsonAlias`、`JsonInclude`、`JavaTimeModule`、`SerializationFeature`）。**优先迁移到 Jackson 3**（注入 `tools.jackson.databind.json.JsonMapper`；`JacksonException` 为非受检异常，调整 catch/签名）。Boot 4 的 `spring-boot-jackson2` 过渡方案仅作备选并在报告中说明。
2. **dotenv**：`me.paulschwarz:springboot3-dotenv` → `me.paulschwarz:springboot4-dotenv`（5.1.0，Boot 4 专用 EnvironmentPostProcessor；两者只能留一个）。本地配置在 `backend/src/main/resources/.env`（gitignored，**不要提交**）。
3. **MyBatis-Flex**：`mybatis-flex-spring-boot3-starter` → `mybatis-flex-spring-boot4-starter`（1.11.8 可用；`mybatis-flex-processor` 同步到相同版本）。
4. **Spring AI 2.1 API**：OpenAiChatModel/OllamaChatModel 构建、OpenAiApi、ChatOptions、JdbcChatMemoryRepository、MessageWindowChatMemory、BeanOutputConverter、RetryUtils 等按编译错误适配。
5. 其他依赖（flyway/postgresql/security-crypto/h2/playwright/pdfbox/poi/commonmark/reactor-test）检查 Boot 4 托管版本兼容；显式版本保持或按需升级。

## 验证环境（owner 已配置）
- JDK 21 在 `D:\Program Files\Java\JDK\jdk-21.0.5`（本机默认 `JAVA_HOME` 是 JDK 17，构建/运行需显式设置 JDK 21）。
- 远程数据库配置在 `backend/src/main/resources/.env`：`SMART_RESUME_DB_URL=jdbc:postgresql://192.168.5.36:5432/smart_resume`、`SMART_RESUME_DB_PASSWORD=...`（gitignored，**勿提交**）；数据库 192.168.5.36:5432 可达。
- 测试用 H2（`backend/src/test/resources/application.yml`，`schema-test.sql`）。
- 登录账号：`admin` / `Asd159753`；登录接口 `POST /api/system/login`，请求体 `{"username":"admin","password":"Asd159753"}`；鉴权头 `X-Access-Token`。
- 前端 `.env.local` 指向 `http://192.168.6.223:8080`（本机）；后端未运行时 8080 未监听。

## 验证要求
1. `./mvnw test`（离线/在线按环境）全绿；因升级失效的测试按新版本语义修复，不得删掉有效覆盖。
2. `./mvnw -DskipTests package` 产出 jar。
3. 从仓库根目录用 JDK 21 启动 jar（与 `start.sh` 一致：`java -jar backend/target/backend-<version>.jar`），确认：
   - `.env` 被 `springboot4-dotenv` 加载：数据源指向 192.168.5.36，Flyway 对远程库校验/迁移成功；
   - `GET http://localhost:8080/actuator/health` → 200 UP；
   - `POST /api/system/login`（admin/Asd159753）→ 200 并拿到 token；
   - 带 `X-Access-Token` 调核心接口：简历列表/详情（如 `GET /api/resumes`）、模板目录、AI 配置 `GET /api/ai/configuration` 等 → 200 且结构正常；
   - 若 DB 中已有 AI 配置/模型可用，做一次轻量 AI 调用（如 `/api/ai/chat`）；外部模型不可用时记录实际错误并说明。
   - 验证完停掉后端进程；不得在报告/代码中粘贴密码或 token 原文。
4. 前端不改；如需可启动前端 dev server 验证登录页可用（非必须）。

## 约束
- 不提交：`backend/src/main/resources/.env`、根 `.env`、`frontend/.env.local`、两个既有未提交的 `package-lock.json`、`.trellis/tasks/12-16-agentscope-evaluation/`。
- 不改 DB schema/迁移脚本（除非升级导致必须且经说明）。
- 不切换 AgentScope、不实现 RAG、不改前端/浏览器插件。
- 在分支 `feature/spring-boot-4-spring-ai-2-upgrade` 上工作并提交、push。

## 验收
- [ ] pom 父版本 4.2.0、Spring AI BOM 2.1.0、移除 spring-ai-alibaba-bom。
- [ ] dotenv/MyBatis-Flex 使用 Boot 4 适配 artifact；Jackson 3 迁移完成且编译通过。
- [ ] `./mvnw test` 全绿。
- [ ] 连接远程 DB 启动成功；health UP；admin 登录成功；核心接口 200。
- [ ] 改动已提交并 push 到分支；上述忽略项未提交。
- [ ] REPORT 记录升级项、行为差异、验证结果与未覆盖项。
