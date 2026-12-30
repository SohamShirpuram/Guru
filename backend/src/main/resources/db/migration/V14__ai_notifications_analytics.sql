SET LOCAL search_path = pg_catalog, foundation;

CREATE TABLE foundation.ai_assessments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    pipeline varchar(16) NOT NULL CHECK (pipeline IN ('GRIEVANCE','APPLICATION')),
    resource_id uuid NOT NULL,
    capability varchar(48) NOT NULL,
    mode varchar(16) NOT NULL CHECK (mode IN ('MOCK','LIVE','DISABLED')),
    model_version varchar(64) NOT NULL,
    correlation_id uuid NOT NULL,
    request_digest varchar(64) NOT NULL CHECK (request_digest ~ '^[a-f0-9]{64}$'),
    response_json text NOT NULL,
    confidence double precision CHECK (confidence BETWEEN 0.0 AND 1.0),
    human_review_required boolean NOT NULL DEFAULT true,
    status varchar(16) NOT NULL CHECK (status IN ('COMPLETED','FAILED','FALLBACK')),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp()
);
CREATE INDEX ai_by_resource ON foundation.ai_assessments(pipeline, resource_id, created_at DESC);

CREATE TABLE foundation.notifications (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    recipient_id uuid NOT NULL,
    channel varchar(16) NOT NULL CHECK (channel IN ('IN_APP','EMAIL','SMS','WHATSAPP')),
    event_type varchar(48) NOT NULL,
    resource_type varchar(32) NOT NULL,
    resource_id uuid NOT NULL,
    dedup_key varchar(128) NOT NULL UNIQUE,
    title varchar(160) NOT NULL,
    body varchar(1000) NOT NULL,
    status varchar(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','SENT','FAILED','READ')),
    attempts int NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    sent_at timestamptz,
    read_at timestamptz
);
CREATE INDEX notif_by_recipient ON foundation.notifications(recipient_id, status, created_at DESC);

DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='municipal_app') THEN
        GRANT SELECT, INSERT, UPDATE ON foundation.ai_assessments, foundation.notifications TO municipal_app;
    END IF;
END;
$$;
