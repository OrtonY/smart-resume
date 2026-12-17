export type KnowledgeType = 'DOCUMENT' | 'CODE'

export type KnowledgeStatus = 'EMPTY' | 'PROCESSING' | 'READY' | 'PARTIAL' | 'FAILED'

export type KnowledgeIndexMode = 'FULL' | 'LITE' | 'LEXICAL_ONLY'

export type KnowledgeJobType = 'INGEST_DOCUMENT' | 'INGEST_REPO' | 'REINDEX' | 'DELETE'

export type KnowledgeJobStatus = 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED'

export type KnowledgeDocumentStatus = 'PENDING' | 'READY' | 'PARTIAL' | 'FAILED'

export interface KnowledgeStats {
  documentCount: number
  fileCount: number
  totalBytes: number
  chunkCount: number
  embeddedChunkCount: number
  languages: Record<string, number>
}

export interface KnowledgeJob {
  id: string
  kbId: string
  jobType: KnowledgeJobType
  status: KnowledgeJobStatus
  progress: number
  processedFiles: number
  totalFiles: number
  message: string | null
  createdAt: string
  startedAt: string | null
  finishedAt: string | null
}

export interface KnowledgeFile {
  path: string
  language: string
  sizeBytes: number
  lineCount: number
  indexed: boolean
}

export interface KnowledgeDocument {
  id: string
  filename: string
  status: KnowledgeDocumentStatus
  errorMessage: string | null
}

export interface KnowledgeBase {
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
  files: KnowledgeFile[]
  documents: KnowledgeDocument[]
}

export interface KnowledgeBaseCreateRequest {
  name: string
  type: KnowledgeType
  description?: string
}

export interface KnowledgeUploadResponse {
  jobId: string
}

export interface KnowledgeSearchRequest {
  knowledgeBaseIds: string[]
  query: string
  topK?: number
}

export interface KnowledgeSearchHit {
  kbId: string
  kbName: string
  sourceType: KnowledgeType
  title: string
  path: string | null
  startLine: number | null
  endLine: number | null
  headingPath: string | null
  content: string
  score: number
}

export interface KnowledgeSearchResponse {
  hits: KnowledgeSearchHit[]
}

export interface KnowledgeFileContent {
  path: string
  language: string
  content: string
  truncated: boolean
  sizeBytes: number
}

export interface KnowledgeDocumentContent {
  id: string
  filename: string
  status: KnowledgeDocumentStatus
  errorMessage: string | null
  content: string
}
