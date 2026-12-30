CREATE EXTENSION IF NOT EXISTS pg_trgm WITH SCHEMA public;
CREATE EXTENSION IF NOT EXISTS vector WITH SCHEMA public;

ALTER TABLE foundation.grievances
    ADD COLUMN IF NOT EXISTS search_tsv tsvector,
    ADD COLUMN IF NOT EXISTS embedding vector(384),
    ADD COLUMN IF NOT EXISTS embedding_model_version varchar(80),
    ADD COLUMN IF NOT EXISTS embedded_at timestamptz;

CREATE OR REPLACE FUNCTION foundation.grievance_search_tsv_trigger() RETURNS trigger AS $$
BEGIN
    NEW.search_tsv :=
        setweight(to_tsvector('simple', coalesce(NEW.public_ref, '')), 'A') ||
        setweight(to_tsvector('simple', coalesce(NEW.title, '')), 'A') ||
        setweight(to_tsvector('simple', coalesce(NEW.description, '')), 'B') ||
        setweight(to_tsvector('simple', coalesce(NEW.location_text, '')), 'C');
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_grievances_search_tsv ON foundation.grievances;
CREATE TRIGGER trg_grievances_search_tsv
    BEFORE INSERT OR UPDATE OF public_ref, title, description, location_text
    ON foundation.grievances
    FOR EACH ROW EXECUTE FUNCTION foundation.grievance_search_tsv_trigger();

UPDATE foundation.grievances
SET search_tsv =
    setweight(to_tsvector('simple', coalesce(public_ref, '')), 'A') ||
    setweight(to_tsvector('simple', coalesce(title, '')), 'A') ||
    setweight(to_tsvector('simple', coalesce(description, '')), 'B') ||
    setweight(to_tsvector('simple', coalesce(location_text, '')), 'C')
WHERE search_tsv IS NULL;

CREATE INDEX IF NOT EXISTS idx_grievances_filter_btree
    ON foundation.grievances (municipality_id, ward_id, status, severity, category_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_grievances_search_tsv_gin
    ON foundation.grievances USING gin (search_tsv);

CREATE INDEX IF NOT EXISTS idx_grievances_text_trgm_gin
    ON foundation.grievances USING gin ((coalesce(title, '') || ' ' || coalesce(description, '')) gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_grievances_embedding_hnsw
    ON foundation.grievances USING hnsw (embedding vector_cosine_ops)
    WITH (m = 16, ef_construction = 64);

CREATE TABLE IF NOT EXISTS foundation.embedding_jobs (
    id uuid PRIMARY KEY,
    target_type varchar(32) NOT NULL,
    target_id uuid NOT NULL,
    status varchar(24) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED')),
    attempts int NOT NULL DEFAULT 0,
    last_error varchar(512),
    next_retry_at timestamptz NOT NULL DEFAULT now(),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (target_type, target_id)
);

CREATE INDEX IF NOT EXISTS idx_embedding_jobs_pending
    ON foundation.embedding_jobs (status, next_retry_at);

CREATE TABLE IF NOT EXISTS foundation.knowledge_documents (
    id uuid PRIMARY KEY,
    municipality_id uuid REFERENCES foundation.municipalities(id) ON DELETE RESTRICT,
    doc_type varchar(40) NOT NULL CHECK (doc_type IN (
        'POLICY', 'PROCEDURE', 'SCHEME', 'FAQ', 'CATEGORY_MASTER', 'HISTORICAL_RESOLUTION', 'SOP', 'APPROVED_DOCUMENT')),
    title varchar(255) NOT NULL,
    language varchar(8) NOT NULL DEFAULT 'EN',
    source_uri varchar(512),
    version int NOT NULL DEFAULT 1,
    access_scope varchar(24) NOT NULL DEFAULT 'PUBLIC' CHECK (access_scope IN ('PUBLIC', 'CITIZEN', 'OFFICER', 'ADMIN')),
    scan_status varchar(24) NOT NULL DEFAULT 'CLEAN' CHECK (scan_status IN ('PENDING', 'CLEAN', 'INFECTED', 'SCAN_FAILED')),
    active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS foundation.knowledge_chunks (
    id uuid PRIMARY KEY,
    document_id uuid NOT NULL REFERENCES foundation.knowledge_documents(id) ON DELETE RESTRICT,
    chunk_index int NOT NULL,
    content text NOT NULL,
    metadata_json text NOT NULL DEFAULT '{}',
    search_tsv tsvector NOT NULL,
    embedding vector(384),
    embedding_model_version varchar(80),
    UNIQUE (document_id, chunk_index)
);

CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_tsv_gin
    ON foundation.knowledge_chunks USING gin (search_tsv);

CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_trgm_gin
    ON foundation.knowledge_chunks USING gin (content gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_knowledge_chunks_embedding_hnsw
    ON foundation.knowledge_chunks USING hnsw (embedding vector_cosine_ops)
    WITH (m = 16, ef_construction = 64);

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'municipal_app') THEN
        GRANT SELECT, INSERT, UPDATE, DELETE ON
            foundation.embedding_jobs,
            foundation.knowledge_documents,
            foundation.knowledge_chunks
        TO municipal_app;
    END IF;
END $$;
