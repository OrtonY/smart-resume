-- RAG knowledge base MVP: embedding configuration, knowledge bases, documents, code files, chunks and jobs.
-- pgvector is used for optional semantic search; pg_trgm powers the lexical-only fallback (including Chinese text).
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

ALTER TABLE ai_configurations ADD COLUMN IF NOT EXISTS embedding_vendor VARCHAR(32);
ALTER TABLE ai_configurations ADD COLUMN IF NOT EXISTS embedding_base_url VARCHAR(500);
ALTER TABLE ai_configurations ADD COLUMN IF NOT EXISTS embedding_api_key VARCHAR(1000);
ALTER TABLE ai_configurations ADD COLUMN IF NOT EXISTS embedding_model VARCHAR(255);
ALTER TABLE ai_configurations ADD COLUMN IF NOT EXISTS embedding_dimensions INTEGER;

CREATE TABLE IF NOT EXISTS knowledge_bases (
    id VARCHAR(36) PRIMARY KEY,
    user_id BIGINT NOT NULL,
    name VARCHAR(255) NOT NULL,
    description VARCHAR(1000) NOT NULL DEFAULT '',
    type VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL,
    index_mode VARCHAR(16) NOT NULL,
    embedding_model VARCHAR(255),
    embedding_dim INTEGER,
    stats_json TEXT NOT NULL DEFAULT '{}',
    repo_map TEXT,
    error_message TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_knowledge_bases_user ON knowledge_bases (user_id);

CREATE TABLE IF NOT EXISTS knowledge_documents (
    id VARCHAR(36) PRIMARY KEY,
    kb_id VARCHAR(36) NOT NULL,
    user_id BIGINT NOT NULL,
    filename VARCHAR(500) NOT NULL,
    mime_type VARCHAR(200),
    size_bytes BIGINT NOT NULL DEFAULT 0,
    sha256 VARCHAR(64),
    storage_path VARCHAR(1000),
    page_count INTEGER,
    status VARCHAR(16) NOT NULL,
    error_message TEXT,
    metadata_json TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_knowledge_documents_kb ON knowledge_documents (kb_id);

CREATE TABLE IF NOT EXISTS knowledge_files (
    id BIGSERIAL PRIMARY KEY,
    kb_id VARCHAR(36) NOT NULL,
    user_id BIGINT NOT NULL,
    path VARCHAR(1000) NOT NULL,
    language VARCHAR(32),
    size_bytes BIGINT NOT NULL DEFAULT 0,
    sha256 VARCHAR(64),
    line_count INTEGER NOT NULL DEFAULT 0,
    is_indexed BOOLEAN NOT NULL DEFAULT FALSE,
    outline_json TEXT,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_knowledge_files_kb_path ON knowledge_files (kb_id, path);

CREATE TABLE IF NOT EXISTS knowledge_chunks (
    id BIGSERIAL PRIMARY KEY,
    kb_id VARCHAR(36) NOT NULL,
    user_id BIGINT NOT NULL,
    source_type VARCHAR(16) NOT NULL,
    source_ref VARCHAR(1000) NOT NULL,
    chunk_index INTEGER NOT NULL DEFAULT 0,
    content TEXT NOT NULL,
    token_count INTEGER NOT NULL DEFAULT 0,
    metadata_json TEXT,
    embedding vector,
    lexical_text TEXT,
    embedding_model VARCHAR(255),
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_kb ON knowledge_chunks (kb_id);
CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_kb_model ON knowledge_chunks (kb_id, embedding_model);
CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_lexical_trgm ON knowledge_chunks USING gin (lexical_text gin_trgm_ops);

CREATE TABLE IF NOT EXISTS knowledge_jobs (
    id VARCHAR(36) PRIMARY KEY,
    kb_id VARCHAR(36) NOT NULL,
    user_id BIGINT NOT NULL,
    job_type VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL,
    progress INTEGER NOT NULL DEFAULT 0,
    processed_files INTEGER NOT NULL DEFAULT 0,
    total_files INTEGER NOT NULL DEFAULT 0,
    message TEXT,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    started_at TIMESTAMP,
    finished_at TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_knowledge_jobs_kb ON knowledge_jobs (kb_id, created_at);
