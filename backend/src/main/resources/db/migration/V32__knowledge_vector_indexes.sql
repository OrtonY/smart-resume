-- HNSW indexes for the dimension-agnostic knowledge_chunks.embedding column.
-- pgvector can only index rows with fixed dimensions, so each common dimension gets a partial
-- expression index. Queries must repeat the same cast expression and vector_dims predicate
-- to let the planner use the matching index (see KnowledgeRetrievalService).
CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_embedding_hnsw_384
    ON knowledge_chunks USING hnsw ((embedding::vector(384)) vector_cosine_ops)
    WHERE vector_dims(embedding) = 384;

CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_embedding_hnsw_768
    ON knowledge_chunks USING hnsw ((embedding::vector(768)) vector_cosine_ops)
    WHERE vector_dims(embedding) = 768;

CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_embedding_hnsw_1024
    ON knowledge_chunks USING hnsw ((embedding::vector(1024)) vector_cosine_ops)
    WHERE vector_dims(embedding) = 1024;

CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_embedding_hnsw_1536
    ON knowledge_chunks USING hnsw ((embedding::vector(1536)) vector_cosine_ops)
    WHERE vector_dims(embedding) = 1536;

-- 3072-dim vectors exceed the vector(2000) HNSW limit; index half precision instead.
CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_embedding_hnsw_3072
    ON knowledge_chunks USING hnsw ((embedding::halfvec(3072)) halfvec_cosine_ops)
    WHERE vector_dims(embedding) = 3072;

-- Speeds up per-source deletes during incremental reindex and document content joins.
CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_kb_source
    ON knowledge_chunks (kb_id, source_ref);
