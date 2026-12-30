SET LOCAL search_path = pg_catalog, foundation;

CREATE TABLE foundation.security_detections (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type varchar(64) NOT NULL,
    severity varchar(16) NOT NULL CHECK (severity IN ('INFO','LOW','MEDIUM','HIGH','CRITICAL')),
    actor_id uuid,
    source_key varchar(128),
    detail varchar(256),
    correlation_id uuid NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT statement_timestamp()
);
CREATE INDEX sec_det_time ON foundation.security_detections(severity, occurred_at DESC);

CREATE TABLE foundation.audit_chain (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    seq bigserial NOT NULL UNIQUE,
    event_ref uuid NOT NULL,
    prev_hmac varchar(64) NOT NULL CHECK (prev_hmac ~ '^[a-f0-9]{64}$'),
    entry_hmac varchar(64) NOT NULL CHECK (entry_hmac ~ '^[a-f0-9]{64}$'),
    occurred_at timestamptz NOT NULL DEFAULT statement_timestamp()
);

DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='municipal_app') THEN
        GRANT SELECT, INSERT ON foundation.security_detections, foundation.audit_chain TO municipal_app;
        GRANT USAGE, SELECT ON SEQUENCE foundation.audit_chain_seq_seq TO municipal_app;
    END IF;
END;
$$;
