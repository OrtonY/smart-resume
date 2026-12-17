# RAG MVP API contract (backend ↔ frontend)

All endpoints are under `/api` (global prefix), authenticated by existing `X-Access-Token` header and existing `{success,data,message}` envelope. Dates are ISO local date-time strings.

## AI configuration

`GET /api/ai/configuration` returns:

```json
{
  "vendor": "OpenAI",
  "baseUrl": "https://api.openai.com",
  "apiKey": "sk-...",
  "modelName": "gpt-4o-mini",
  "configured": true,
  "embeddingVendor": "Ollama",
  "embeddingBaseUrl": "http://192.168.5.36:11434",
  "embeddingApiKey": "",
  "embeddingModelName": "qwen3-embedding:0.6b",
  "embeddingDimensions": 1024,
  "embeddingApiKeyConfigured": false,
  "embeddingConfigured": true
}
```

Unset strings may be null (API-key fields default to `""`). `embeddingVendor` is `Ollama` or `OpenAI` when configured.
Owner decision (2026-12-17): the authenticated owner receives the actual stored `apiKey` and `embeddingApiKey` in plain text
so reopening the settings form prefills both keys and "fetch models" can be called without re-entering them.
`embeddingApiKeyConfigured` is kept for backward compatibility.

`PUT /api/ai/configuration` — existing payload `{vendor, baseUrl, apiKey, modelName}` unchanged; it never modifies the embedding configuration and returns the extended configuration.

`PUT /api/ai/configuration/embedding` — payload:

```json
{
  "vendor": "Ollama",
  "baseUrl": "http://192.168.5.36:11434",
  "apiKey": "",
  "modelName": "qwen3-embedding:0.6b",
  "dimensions": 1024
}
```

- `vendor`: `Ollama` or `OpenAI` (case-insensitive input accepted). Other values → 400.
- `baseUrl`: optional; defaults: Ollama `http://localhost:11434`, OpenAI `https://api.openai.com`.
- `apiKey`: blank keeps existing stored key (for Ollama blank is fine; for OpenAI required unless a key was already stored).
- `modelName`: **blank clears the embedding configuration** (returns to no-embedding / lexical-only fallback).
- `dimensions`: optional integer; can be omitted. Backend stores dimension after first successful embedding if omitted.

Response is the same extended configuration object (including `apiKey` and `embeddingApiKey`).

Frontend behavior (2026-12-17): both Chat and Embedding tabs render forms prefilled from GET (including keys);
the Embedding form has its own "fetch models" action using its current vendor/baseUrl/apiKey; the
separate Embedding status Alert and Clear Embedding button were removed. The form fields themselves show the
current configuration. Embedding model name may still be cleared and saved to disable Embedding, or cleared via API.

## Knowledge bases

### Object shapes

```ts
type KnowledgeType = 'DOCUMENT' | 'CODE'
type KnowledgeStatus = 'EMPTY' | 'PROCESSING' | 'READY' | 'PARTIAL' | 'FAILED'
type KnowledgeIndexMode = 'FULL' | 'LITE' | 'LEXICAL_ONLY'

interface KnowledgeStats {
  documentCount: number
  fileCount: number
  totalBytes: number
  chunkCount: number
  embeddedChunkCount: number
  languages: Record<string, number>
}

interface KnowledgeJob {
  id: string
  kbId: string
  jobType: 'INGEST_DOCUMENT' | 'INGEST_REPO' | 'REINDEX' | 'DELETE'
  status: 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED'
  progress: number // 0..100
  processedFiles: number
  totalFiles: number
  message: string | null
  createdAt: string
  startedAt: string | null
  finishedAt: string | null
}

interface KnowledgeFile {
  path: string
  language: string
  sizeBytes: number
  lineCount: number
  indexed: boolean
}

interface KnowledgeDocument {
  id: string
  filename: string
  status: 'PENDING' | 'READY' | 'PARTIAL' | 'FAILED'
  errorMessage: string | null
}

interface KnowledgeBase {
  id: string
  name: string
  description: string
  type: KnowledgeType
  status: KnowledgeStatus
  indexMode: KnowledgeIndexMode
  embeddingModel: string | null
  embeddingDim: number | null
  stats: KnowledgeStats
  errorMessage: string | null
  createdAt: string
  updatedAt: string
  latestJob: KnowledgeJob | null
  files: KnowledgeFile[]       // populated in detail; may be [] in list
  documents: KnowledgeDocument[] // populated in detail; may be [] in list
}
```

### Endpoints

- `GET /api/knowledge-bases` → `KnowledgeBase[]` (newest first; `files` and `documents` may be empty).
- `POST /api/knowledge-bases` body `{name, type, description?}` → `KnowledgeBase`. `type`: `DOCUMENT` or `CODE`; name required max 120.
- `GET /api/knowledge-bases/{id}` → `KnowledgeBase` with `files` and `documents` populated.
- `DELETE /api/knowledge-bases/{id}` → `null` (deletes DB rows + stored workspace).
- `POST /api/knowledge-bases/{id}/documents` `multipart/form-data`, repeated part **`files`** (pdf/docx/pptx/xlsx/md/txt/html; multiple allowed) → `{jobId: string}`. Only for `DOCUMENT` KBs.
- `POST /api/knowledge-bases/{id}/repository` `multipart/form-data`, part **`file`** (single `.zip`, ≤300MB) → `{jobId: string}`. Only for `CODE` KBs.
- `POST /api/knowledge-bases/{id}/reindex` → `{jobId: string}`.
- `GET /api/knowledge-bases/{id}/jobs/{jobId}` → `KnowledgeJob`.
- `POST /api/knowledge-bases/search` body `{knowledgeBaseIds: string[], query: string, topK?: number}` → `{hits: KnowledgeSearchHit[]}`

```ts
interface KnowledgeSearchHit {
  kbId: string
  kbName: string
  sourceType: 'DOCUMENT' | 'CODE'
  title: string          // document filename, or code symbol/file path
  path: string | null    // code path or document filename
  startLine: number | null
  endLine: number | null
  headingPath: string | null
  content: string
  score: number
}
```

Uploads return immediately; poll `GET /api/knowledge-bases/{id}` every ~1.5s while `status === 'PROCESSING'` (or inspect `latestJob.status`). The `latestJob` is the most recent job; progress is 0–100. When processing completes, refresh detail. Errors surface through `status: 'FAILED'` / `latestJob.message` / `errorMessage`.

## Resume chat integration

`POST /api/ai/chat/stream` and `POST /api/ai/chat` request gains optional fields:

```json
{
  "message": "...",
  "conversationId": "...",
  "resumeId": "...",
  "style": "NORMAL",
  "knowledgeBaseIds": ["kb-id-1"],
  "knowledgeMode": "AUTO"
}
```

`knowledgeMode`: `AUTO` (default) | `FORCE` | `OFF`. `knowledgeBaseIds` omitted/empty = existing behavior.

SSE (`/api/ai/chat/stream`) keeps existing `message`/`suggestion`/`done`/`error` events and may additionally emit a `sources` event right before `done` (after `suggestion`). Its `content` is a JSON string:

```json
{
  "used": true,
  "sources": [
    {
      "index": 1,
      "kbId": "...",
      "kbName": "...",
      "sourceType": "CODE",
      "title": "AiAgentService",
      "location": "backend/src/main/java/.../AiAgentService.java:134-175",
      "content": "snippet..."
    }
  ]
}
```

The `sources` event is emitted only when the backend actually used the knowledge base for this turn. `used: true` with `sources: []` means knowledge retrieval was triggered but found nothing → UI should show that no supporting material was found. If the event is absent, show no knowledge UI for that turn.
