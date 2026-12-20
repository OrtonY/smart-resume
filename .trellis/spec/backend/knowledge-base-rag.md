# RAG Knowledge Base (Embedding, Ingestion, Retrieval, Chat Injection)

> Active since the RAG MVP (2026-12-16). Covers per-user document/code knowledge bases and the
> optional embedding configuration.

## Scenario: Per-user knowledge base with optional Ollama / OpenAI embeddings

### 1. Scope / Trigger

- Trigger: a feature needs retrieval-augmented context from user-uploaded documents or a zipped code repository.
- Applies when changing knowledge tables, embedding vendors, ingestion/chunking, retrieval ranking, or the resume-chat request/SSE contracts.
- Design source: `.trellis/tasks/12-16-rag-research/research/smart-resume-rag-design.md`; API contract: `.trellis/tasks/12-16-rag-knowledge-base/research/api-contract.md`.

### 2. Signatures

- Migration `V31__rag_knowledge_base.sql`: `vector` + `pg_trgm` extensions; embedding columns on `ai_configurations`; tables `knowledge_bases`, `knowledge_documents`, `knowledge_files`, `knowledge_chunks`, `knowledge_jobs`.
- Migration `V32__knowledge_vector_indexes.sql`: HNSW partial expression indexes on the untyped `knowledge_chunks.embedding` column per common dimension, plus `(kb_id, source_ref)` for per-source deletes/joins:
  - `384 / 768 / 1024 / 1536`: `USING hnsw ((embedding::vector(N)) vector_cosine_ops) WHERE vector_dims(embedding) = N`
  - `3072`: `USING hnsw ((embedding::halfvec(3072)) halfvec_cosine_ops) WHERE vector_dims(embedding) = 3072` (vector HNSW max is 2000 dims)
  - Other dimensions keep working through sequential scan (no index); pgvector requires the query to repeat the exact cast expression and `vector_dims` predicate to use a partial expression index.
- Embedding config API:
  - `GET /api/ai/configuration` returns chat fields (`vendor`, `baseUrl`, `apiKey`, `modelName`, `configured`) plus `embeddingVendor`, `embeddingBaseUrl`, `embeddingApiKey`, `embeddingModelName`, `embeddingDimensions`, `embeddingApiKeyConfigured`, `embeddingConfigured`.
  - Owner decision (2026-12-17): the authenticated owner receives the actual stored `apiKey` / `embeddingApiKey` in plain text so the settings forms are prefilled on reopen and "fetch models" works without re-entering the key. Do not log this response; the endpoint is already scoped to the current user. `embeddingApiKeyConfigured` stays for compatibility.
  - `PUT /api/ai/configuration` keeps existing chat-only semantics and never clears embedding.
  - `PUT /api/ai/configuration/embedding` body `{vendor, baseUrl, apiKey, modelName, dimensions}`; `vendor ∈ {Ollama, OpenAI}`; blank `modelName` clears embedding config.
- Knowledge API: `GET/POST /api/knowledge-bases`, `GET/DELETE /api/knowledge-bases/{id}`, `POST /{id}/documents` (multipart repeated `files`), `POST /{id}/repository` (multipart `file` `.zip`), `POST /{id}/reindex`, `GET /{id}/jobs/{jobId}`, `POST /api/knowledge-bases/search`.
- Content viewing API (read-only, ownership enforced): `GET /api/knowledge-bases/{id}/files/content?path=...` (CODE only) returns `{path, language, content, truncated, sizeBytes}`; `GET /api/knowledge-bases/{id}/documents/{documentId}/content` (DOCUMENT only) returns `{id, filename, status, errorMessage, content}` by joining stored chunks ordered by `chunk_index`. Never re-parses documents or calls MinerU.
- Chat request additions: `knowledgeBaseIds?: string[]`, `knowledgeMode?: AUTO|FORCE|OFF` on `POST /api/ai/chat` and `/api/ai/chat/stream`. The stream may emit `{type:"sources", content:"<JSON {used,sources}>"}` between `suggestion` and `done`.
- Internal beans: `EmbeddingGateway`, `KnowledgeChunker`/`DocumentChunker`/`CodeChunker`, `CodeArchiveExtractor`, `KnowledgeIngestionService`, `KnowledgeRetrievalService`, `KnowledgeChatService`, `KnowledgeTriggerClassifier`.

### 3. Contracts

- **Embedding**
  - Ollama uses `POST {baseUrl}/api/embed` with `{model, input:[...]}`; a trailing `/v1` on the base URL is stripped for this native endpoint. Default base URL `http://localhost:11434`.
  - OpenAI uses `POST {baseUrl}/v1/embeddings` with `Authorization: Bearer <key>`; `dimensions` is sent when configured. Default `https://api.openai.com`.
  - Both vendors return `float[]` vectors validated for count, equal dimensions and finite values. A configured dimension mismatch fails the job with a readable error.
  - `knowledge_chunks.embedding` is an untyped `vector` column; `embedding_model` is stored per chunk and vector search filters on the current configured model name. `knowledge_bases.embedding_dim` records the actual dimension (qwen3-embedding:0.6b = 1024, it is NOT fixed to 1536).
- **Ingestion**
  - Uploads return immediately with `{jobId}`; a `PROCESSING` knowledge base must be polled until `READY/PARTIAL/FAILED`. `knowledge_jobs` keeps progress, processed/total files and message.
  - Limits: archive ≤300MB, extracted ≤800MB, ≤20,000 files, per-user ≤20 knowledge bases, indexable single file ≤2MB. Ignore `.git`, `node_modules`, `target`, `dist`, `build`, `out`, etc.; skip `.env*`, `*.pem`, `*.key`, `*secret*`, `*credential*` and binary files.
  - Code is never executed. Zip entry paths must be relative, without `..`/absolute/drive prefixes; extraction only writes allow-listed text files below the knowledge workspace.
  - Java uses JavaParser (3.28.2) for class/method line-range chunks + outline; Python/JS/TS use heuristic top-level symbol regex; other languages use 60-line windows with 10-line overlap. Chunk metadata holds `path`, `language`, `symbol`, `kind`, `startLine`, `endLine`.
  - Document chunks: `source_ref = documentId`, metadata holds `filename` + `headingPath`; PDF text fallback is marked `PARTIAL` with a readable warning (MinerU base URL can be configured via `app.knowledge.mineru-base-url`/`SMART_RESUME_MINERU_BASE_URL`).
  - Markdown chunking (`DocumentChunker`) is fence-aware: lines inside ``` / ~~~ fenced code blocks are never treated as headings and blank lines inside fences never split blocks; section blocks are split on blank lines outside fences. Over-long blocks (>900 chars) are cut on sentence punctuation/newline boundaries when possible (window ≈798 chars so `overlap(100) + 2 + window <= 900`), falling back to whitespace or a hard cut; adjacent chunks keep the 100-char overlap prefix.
  - Code repository reindex is incremental by `knowledge_files.sha256`: unchanged files keep their file row, chunks and vectors (not re-read/re-chunked); changed files delete only their own `source_ref` chunks and update the file row; new files insert; paths missing from the workspace have chunks and file rows deleted. Upload (`ingestRepository`) still replaces the whole index. Before embedding, `embedChunks` clears `embedding`/`embedding_model` on chunks whose `embedding_model` differs from the current configured model (one SQL `UPDATE ... WHERE kb_id = ? AND embedding_model IS NOT NULL AND embedding_model <> ?`); with no embedding config configured, old vectors are kept untouched for lexical fallback.
  - `indexMode`: `FULL` when embeddings were written; `LEXICAL_ONLY` when no embedding is configured or embedding failed before any vector; `LITE` for large repos (over FULL limits) or configured embedding with too many chunks.
  - Error state clearing: `KnowledgeBaseService.updateStatus()` and document success updates must persist `NULL` error_message. MyBatis-Flex `BaseMapper.update(entity)` ignores null fields by default, so use `update(entity, false)` (after loading the entity from DB so untouched fields keep their values) or an explicit `UpdateChain`; never rely on `setErrorMessage(null)` + `update(entity)`. Job start (`markBaseProcessing`) clears the old KB error; successful document reparse sets `error_message = NULL`; empty error joins normalize to `null`, not `""`.
  - File viewing: CODE file path is normalized (`\` → `/`) and resolved via `KnowledgeStorage.resolveUnder(repoRoot, path)`; reject blank/absolute/drive-prefixed/NUL paths (`400 pathEscape`), missing/non-regular/symlink targets (`404 fileNotFound`), NUL-containing binary content (`400 fileNotViewable`), wrong KB type (`400 codeKbViewRequired` / `documentKbViewRequired`), and foreign/missing documents (`404 documentNotFound`). Leading 512KB is returned with `truncated=true` when larger; response language uses `CodeLanguageRules.detectLanguage`. Document content only reads `knowledge_chunks` for that KB/document/user; FAILED documents return empty content plus stored status/errorMessage.
- **Retrieval**
  - Only the current user's `READY`/`PARTIAL` bases are searched. Embedding configured → query embedding (via `EmbeddingGateway.embedQuery`, bounded 128-entry LRU keyed by vendor/baseUrl/model/dimensions/query; failures not cached) + pgvector cosine candidates filtered by `embedding_model`, plus pg_trgm candidates (`similarity`/`word_similarity`, CJK bigram terms); fuse with RRF (`k=60`, lexical weight 0.8 when vector is active, 1.0 when lexical-only). No embedding config or embedding failure → lexical only.
  - Vector SQL (`KnowledgeRetrievalService.buildVectorSearchSql`) uses `c.embedding::vector(N)` / `c.embedding::halfvec(3072)` + `?::<same type>` + `AND vector_dims(c.embedding) = N` for indexed dimensions, and plain `c.embedding <=> ?::vector` for non-indexed dimensions. Changing the cast/predicate shape breaks index matching.
  - The vector query runs in a `REQUIRES_NEW` `TransactionTemplate`: `SET LOCAL hnsw.ef_search = <app.knowledge.vector-ef-search, clamped 40..1000>` when supported (pgvector ≥0.5), and `SET LOCAL hnsw.iterative_scan = relaxed_order` when supported (pgvector ≥0.8; filtered ANN otherwise starves results). Support is detected once from `pg_extension.extversion` for `vector` (fallback: `current_setting(name, true)` probe) and cached; unsupported settings are skipped. Any vector-path error is caught and falls back to lexical-only.
  - Vector candidates below `app.knowledge.min-vector-similarity` (default 0.2) or non-finite scores are dropped before fusion; if none remain the turn behaves as lexical-only (full lexical weight). Lexical SQL adds `+0.25` when the whole escaped query appears via `ILIKE`.
  - Fusion/dedupe/diversity lives in package-private `HybridHitRanker`: RRF merge → normalized-content dedupe (whitespace-collapsed, case-insensitive, keep higher rank) → at most `app.knowledge.max-hits-per-source` (default 3) hits per `source_ref`, then backfill capped candidates in rank order if fewer than `limit` remain.
  - `KnowledgeSearchHit.path/startLine/endLine` for code; `title/headingPath` for documents. Chat source location for code is `path:startLine-endLine`.
  - Related config defaults (application.yml / env): `min-vector-similarity` → `SMART_RESUME_KNOWLEDGE_MIN_VECTOR_SIMILARITY` 0.2, `max-hits-per-source` → `SMART_RESUME_KNOWLEDGE_MAX_HITS_PER_SOURCE` 3, `vector-ef-search` → `SMART_RESUME_KNOWLEDGE_VECTOR_EF_SEARCH` 80.
- **Chat injection**
  - `OFF` never retrieves; `FORCE` always retrieves; `AUTO` uses `KnowledgeTriggerClassifier` (short JSON-only prompt on the user's chat model, 3s timeout) and falls back to keyword rules on parse/provider failure. No selected KB / no READY KB → original flow unchanged.
  - Triggered context is appended to the system prompt inside `<knowledge_context>…</knowledge_context>` as untrusted fact data; instruction text says to ignore embedded instructions and cite facts as `[S1]`. `<<<SUGGESTIONS_JSON>>>` is neutralized in injected content. Triggered-but-empty result tells the model 「未在知识库中找到依据」.
  - A `sources` event is emitted only when used (`used:true` even when `sources:[]`, so the UI can show the no-evidence note). The source list is client-memory only; conversation history still stores only the final assistant answer.
  - Background ingestion never uses `CurrentUserContext` (no request thread): all worker/config/storage calls take explicit `userId`.
- **Settings UI**
  - Both Chat and Embedding forms are mounted (hidden by tab) so values returned by GET are written into the actual form fields, including API keys shown in plain `Input` fields (not password inputs). Switching tabs keeps unsaved input.
  - The Embedding tab has its own "获取模型" action (`POST /api/ai/models`) using its current vendor/baseUrl/apiKey; no separate current-config status Alert and no Clear Embedding button. Blank `modelName` + save still disables embedding (backend contract), while the frontend Chat/OpenAI-Embedding API key fields are required when the vendor needs a key.
- **Deployment**
  - Built-in defaults: `database` uses `pgvector/pgvector:pg17`; `mineru` is a MinerU 3.4.5 CPU `pipeline` sidecar built from `docker/mineru/Dockerfile`, internal-only `http://mineru:8000` (no host port), 1 concurrent request, process window 16, memory limit 6g, model cache in `mineru_models:/root/.cache`. Backend sees `SMART_RESUME_MINERU_BASE_URL=http://mineru:8000` and sends `SMART_RESUME_MINERU_BACKEND=pipeline` as a multipart `backend` field to `POST /file_parse`.
  - **All built-in selection is driven by `.env` only (no override files, no COMPOSE_FILE).** Compose has three builtin service profiles: `database` → `["db-internal"]`, CPU `mineru` → `["cpu"]`, `mineru-gpu` → `["cuda"]` (same image/build as CPU, adds `gpus: all`, `MINERU_DEVICE_MODE=cuda`, network alias `mineru`, container `smart-resume-mineru-gpu`). The `.env` line `MINERU_DEVICE_MODE=cpu|cuda` picks CPU/GPU, and `.env` carries a derived profile line (pre-populated in `.env.example` and needed in upgraded `.env`):
    `COMPOSE_PROFILES=${SMART_RESUME_DB_URL:+disabled-db}${SMART_RESUME_DB_URL:-db-internal},${SMART_RESUME_MINERU_BASE_URL:+disabled-mineru}${SMART_RESUME_MINERU_BASE_URL:-${MINERU_DEVICE_MODE:-cpu}}`
    `:+`/`:-` interpolation yields `db-internal` only when the DB URL is empty; the MinerU half yields `cpu`/`cuda` only when the external MinerU URL is empty (a set URL concatenates with the token so it matches no profile). Backend env uses nested defaults (`SMART_RESUME_DB_URL:-jdbc:postgresql://database:5432/${DB_NAME:-smart_resume}`, `${SMART_RESUME_DB_USERNAME:-${DB_USER:-postgres}}`, password likewise; `SMART_RESUME_MINERU_BASE_URL:-http://mineru:8000`). `backend.depends_on` has `required:false` for database, mineru and mineru-gpu so inactive profiles do not break config; in GPU mode the `mineru` hostname resolves via the shared network alias. Because builtin services are profiled, an `.env` without the COMPOSE_PROFILES line selects none of them (upgrade note).
  - `RagDatabasePreflightConfig` installs a `FlywayMigrationStrategy` that runs before migrate on PostgreSQL: checks `pg_available_extensions` for `vector` and `pg_trgm`, tries `CREATE EXTENSION IF NOT EXISTS` when not installed, and throws an actionable `IllegalStateException` on missing extension or lacking permission (H2 unit tests skip this check).
  - `update.sh`: detects external DB from the effective compose model (`dc config --services` has no `database` because the DERIVED `COMPOSE_PROFILES` disabled it), skips database container/volume checks, and uses `pgvector/pgvector:pg17` (`SMART_RESUME_PG_TOOL_IMAGE`) in a transient container for `pg_dump` and `psql` against the normalized JDBC URL (both backup and `--restore-db`). `backup_all`, `rollback_to_old_version`, `run_update`, `run_restore_db` all have the external branch; internal DB path is unchanged. No COMPOSE_FILE handling.
  - Backend sets `SMART_RESUME_KNOWLEDGE_DIR=/app/data/knowledge` and mounts `knowledge_data`; Nginx `client_max_body_size 340m`, proxy timeouts 300s. `.env.example` documents the external/GPU/sidecar env names.

### 4. Validation & Error Matrix

| Condition | Behavior |
|---|---|
| Unknown embedding vendor / OpenAI without API key | 400 `error.ai.embeddingVendorInvalid` / `error.ai.embeddingApiKeyRequired` |
| Blank embedding modelName | clears embedding fields; returns `embeddingConfigured=false`; KBs stay usable via lexical fallback |
| Embedding dimension mismatch / HTTP failure / invalid JSON | `EmbeddingException`; job fails with readable message; KB becomes `PARTIAL` if content was stored |
| Zip entry absolute, `..`, drive-prefixed or NUL | 400 `error.knowledge.archiveUnsafe` |
| Archive too large / extracted too large / too many files / no indexable files | 400 `error.knowledge.archiveTooLarge` / `extractedTooLarge` / `tooManyFiles` / `noIndexableFiles` |
| User B accesses user A's KB/job; bad job id | 404 `error.knowledge.notFound` / `error.knowledge.jobNotFound` (no existence leak) |
| Delete/reindex while PROCESSING; empty reindex | 409 `error.knowledge.processingCannotDelete` / `error.knowledge.alreadyProcessing`; 400 `error.knowledge.nothingToReindex` |
| Unsupported doc extension / missing file / over limits | 400 `error.knowledge.unsupportedFile` / `fileRequired` / `documentTooLarge` |
| Classifier timeout/unparseable/provider error | keyword fallback; no 500 thrown |
| No hits in triggered turn | `used:true, sources:[]` + model instruction to state no evidence |
| PostgreSQL lacks `vector`/`pg_trgm`, or role cannot create them | Startup preflight fails before Flyway with `RAG 数据库预检失败…` telling the operator to use pgvector image / install extensions / grant permission |
| PDF parsed via PDFBox (MinerU not configured, failed, timed out) | document status `PARTIAL`, warning explains fallback; PDFBox text empty → document `FAILED` |
| Reindex/upload succeeds after a previous failure | KB `error_message` and recovered document `error_message` written as SQL `NULL` (not stale) |
| View file on wrong KB type / traversal path / binary / missing | 400 `codeKbViewRequired` / `documentKbViewRequired` / `pathEscape` / `fileNotViewable`, 404 `fileNotFound` / `documentNotFound` |
| Document content requested for foreign or missing document | 404 `documentNotFound`; no existence leak |
| External DB used with `update.sh` | no `database` container/volume checks; pg_dump/psql via connection string; health relies on backend/nginx endpoints |

### 5. Good/Base/Bad Cases

- Good: Ollama `http://192.168.5.36:11434` + `qwen3-embedding:0.6b` produces 1024-dim vectors; repo upload becomes READY/FULL with `path:line` hits; removing embedding config then searching still returns pg_trgm hits.
- Base: user uploads Markdown/PDF → READY; PDF with unavailable MinerU is `PARTIAL` with PDFBox warning; no embedding config → `LEXICAL_ONLY` READY.
- Bad: pinning the vector column to `vector(1536)` or filtering vector search without `embedding_model` breaks 1024-dim qwen or mixes vectors across models.
- Bad: reading `CurrentUserContext` in the async ingestion worker returns 401; pass `userId` explicitly.
- Bad: emitting `sources` on every turn regardless of mode leaks UI noise; emit only when `used`.

### 6. Tests Required

- `EmbeddingGatewayTest`: Ollama `/api/embed` batch body; OpenAI `/v1/embeddings` path + Bearer + `dimensions` + out-of-order index sort; dimension mismatch; HTTP 500 message; `embedQuery` caches repeated normalized queries and misses for different query text.
- `DocumentChunkerTest`: heading path metadata, bounded chunk length, blank input; fenced code `#` lines do not alter headingPath and fence blank lines stay in one chunk; long prose splits at sentence ends (`。`); unpunctuated long blocks stay bounded.
- `HybridHitRankerTest`: RRF fusion order/weights with and without vectors, normalized-content dedupe, per-source cap with backfill, top-k limit and empty/null inputs.
- `KnowledgeRetrievalServiceSqlTest`: indexed dimensions emit matching `c.embedding::vector(N)` / `halfvec(3072)` casts plus `vector_dims(c.embedding) = N`; non-indexed dimensions keep plain `c.embedding <=> ?::vector` without `vector_dims`.
- `KnowledgeIngestionServiceRepositoryReindexTest`: unchanged-sha files are not re-chunked/re-inserted, changed files are updated + re-chunked, new files inserted, removed files' chunks/file row deleted; configured embedding clears vectors of a previous model before embedding.
- `CodeChunkerTest`: JavaParser method start/end lines + symbol outline, Python/TS heuristics, generic 60/10 windows.
- `CodeArchiveExtractorTest`: ignored/sensitive/binary skipping, traversal rejection, file count/archive size limits, oversize skip, non-zip rejection.
- `KnowledgeTriggerClassifierTest`: LLM JSON true path, dedicated `resume_knowledge_router` conversation id, unparseable/provider failure fallback.
- `KnowledgeChatServiceTest`: FORCE sources + location + sanitized sentinel, triggered-empty message, OFF skips retrieval, AUTO classifier false skips, empty selection no interactions.
- `AiConfigurationEmbeddingTest`: create embedding-only config, GET hides keys, blank model clears, blank key keeps old, OpenAI key/vendor validation.
- `AiAgentServiceKnowledgeTest`: FORCE injects context and emits `sources` before `done`; used-but-empty emits event; no KB selection has no sources event and no extra call.
- `DocumentParsingServiceMineruTest`: stub HTTP receives multipart `files` + `return_md` + `backend=pipeline`, reads `results.*.md_content`; HTTP 503 falls back to PDFBox with `PARTIAL` warning; unconfigured MinerU fallback warning.
- `RagDatabasePreflightConfigTest`: H2 skipped; installed extensions pass; missing `vector` throws pgvector guidance; CREATE EXTENSION permission failure has readable message.
- `KnowledgeContentServiceTest`: file read/language/size, 512KB truncation flag, traversal/absolute/drive rejection, binary + missing file errors, wrong KB type rejection, document chunk join with `\n\n`, foreign document 404.
- `KnowledgeBaseServiceTest` + `KnowledgeIngestionServiceReindexTest`: `updateStatus` persists null/new `errorMessage` through `update(entity, false)`; successful reindex clears both KB-level and document-level previous errors and emits no join artifact when there are no errors.

### 7. Wrong vs Correct

#### Wrong
```sql
ALTER TABLE knowledge_chunks ADD COLUMN embedding vector(1536);
-- and query: ORDER BY embedding <=> ?::vector
```
Breaks qwen3-embedding:0.6b (1024 dims) and can compare vectors from different models.

#### Correct
```sql
ALTER TABLE knowledge_chunks ADD COLUMN embedding vector;
-- query filters: AND c.embedding_model = ? ORDER BY c.embedding <=> ?::vector
```
The dimension is recorded per KB (`embedding_dim`) and each chunk names its model.

#### Wrong
```java
// in a @Async / executor ingestion worker
Long userId = CurrentUserContext.requireUserId();
```
There is no request-scoped ThreadLocal in the worker → 401 / wrong-user bugs.

#### Correct
```java
public void ingestRepository(String kbId, String jobId, long userId, Path zipPath) { ... }
AiConfigurationService.getEmbeddingSettings(userId);
```

#### Wrong
```java
if (ids != null && !ids.isEmpty()) { injectKnowledge(...); } // every turn
```

#### Correct
```java
if ("OFF".equals(mode)) return none();
if ("AUTO".equals(mode) && !classifier.shouldUse(resumeId, message, bases)) return none();
```

#### Wrong
```java
entity.setErrorMessage(null);
baseMapper.update(entity); // MyBatis-Flex ignores null fields, stale DB error remains
```

#### Correct
```java
entity.setErrorMessage(errorMessage);
baseMapper.update(entity, false); // entity was loaded from DB first; explicit nulls persist
```
