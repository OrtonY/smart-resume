# Spring Boot 4.2 / Spring AI 2.1 Stack & Upgrade Conventions

> Active since the backend upgrade to Spring Boot 4.2.0 + Spring AI 2.1.0 (2026-12).

## Confirmed backend stack

| Component | Version / choice |
|---|---|
| Java | 21 |
| Spring Boot parent | 4.2.0 |
| Spring AI BOM | 2.1.0 (`spring-ai-openai`, `spring-ai-ollama`, `spring-ai-client-chat`, `spring-ai-model-chat-memory-repository-jdbc`) |
| Spring AI Alibaba | **not used** — BOM removed; add 2.1.x only when its agentic/DashScope features are actually needed (2.1.x aligns Spring Boot 4.2.0 / Spring AI 2.1.0) |
| JSON | Jackson 3 (`tools.jackson.*`), Boot-managed |
| Persistence | MyBatis-Flex 1.11.8 (`mybatis-flex-spring-boot4-starter` + processor) |
| DB migrations | `spring-boot-starter-flyway` + `flyway-database-postgresql` (Boot 4 split Flyway auto-configuration out of `flyway-core`) |
| dotenv | `me.paulschwarz:springboot4-dotenv` 5.1.0 (keep only one of the Boot 3 / Boot 4 artifacts) |

## Jackson 3 rules

- Inject/use `tools.jackson.databind.json.JsonMapper` (the auto-configured bean); do not inject `com.fasterxml.jackson.databind.ObjectMapper`.
- `JsonProcessingException` → `tools.jackson.core.JacksonException` (unchecked); keep explicit error-code mapping in catch blocks.
- `JsonNode`/`TypeReference`/`JsonNode.fields()` → `tools.jackson.*` types and `properties()` / `isString()` / `asString()`.
- Annotations (`JsonInclude`, `JsonAlias`) stay in `com.fasterxml.jackson.annotation`.
- Date setting: `spring.jackson.datatype.datetime.write-dates-as-timestamps: false` (Jackson 3 moved it from `SerializationFeature`).

## Spring AI 2.1 provider rules

- OpenAI/DeepSeek: build with `OpenAiChatOptions.builder()` (`baseUrl`, `apiKey`, `model`, `temperature`) + `OpenAiChatModel.builder().options(...)`; `OpenAiApi`/`defaultOptions`/`retryTemplate` no longer exist on the builder.
- Compatibility: Spring AI 1.x appended `/v1/chat/completions` to a host-only baseUrl; 2.x appends `/chat/completions` directly. Normalize the model baseUrl to end with `/v1` so existing stored host-only configs keep working (`/v1/models` still uses the raw baseUrl).
- Ollama: `.defaultOptions(...)` → `.options(...)`.
- Jackson 3 is the serialization baseline; do not add `spring-boot-jackson2` unless a hard blocker appears.

## Chat memory schema

- `SPRING_AI_CHAT_MEMORY` follows the Spring AI 2.1 standard schema: `conversation_id`, `content`, `type`, `"timestamp"`, **`sequence_id BIGINT NOT NULL`**, plus indexes on `(conversation_id, "timestamp")` and `(conversation_id, sequence_id)` (Flyway `V30__add_sequence_id_to_spring_ai_chat_memory.sql`).
- Reads order by `sequence_id`; `saveAll` deletes and rewrites a conversation, generating `sequence_id` from 0 in message order.
- Do **not** reintroduce a legacy-schema dialect; tests use the same schema in `src/test/resources/schema-test.sql` (and inline schemas in interview tests).

## dotenv / startup

- `spring-dotenv` reads a `.env` in the current working directory before the classpath. The repo-root `.env` is the Docker deployment config; `backend/src/main/resources/.env` holds local `SMART_RESUME_DB_*` values.
- Local dev: run from `backend/` or pass `--springdotenv.directory=backend/src/main/resources`; Docker deployments use the root `.env` (no code change needed for this).

## Upgrade checklist

- [ ] Keep versions aligned (Boot 4.2 ↔ Spring AI 2.1; Spring AI Alibaba 2.1.x if added later).
- [ ] Migrate Jackson 2 imports to Jackson 3 in main **and** test code.
- [ ] Update H2 test schema when changing DB schema; add a Flyway migration instead of a dialect workaround.
- [ ] Re-run `./mvnw test`, `./mvnw -DskipTests package`, startup against PostgreSQL (Flyway validation + `/actuator/health`), login and core APIs.
