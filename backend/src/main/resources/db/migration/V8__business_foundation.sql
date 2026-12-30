SET LOCAL search_path = pg_catalog, foundation;

CREATE TABLE foundation.idempotency_records (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_id uuid NOT NULL,
    operation varchar(64) NOT NULL,
    idempotency_key varchar(128) NOT NULL,
    request_hash varchar(64) NOT NULL CHECK (request_hash ~ '^[a-f0-9]{64}$'),
    response_status int NOT NULL CHECK (response_status BETWEEN 200 AND 599),
    response_body text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    expires_at timestamptz NOT NULL,
    CHECK (expires_at > created_at),
    UNIQUE (actor_id, operation, idempotency_key)
);
CREATE INDEX idempotency_expiry ON foundation.idempotency_records(expires_at);

CREATE TABLE foundation.transactional_outbox (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    aggregate_type varchar(64) NOT NULL,
    aggregate_id uuid NOT NULL,
    event_type varchar(64) NOT NULL,
    payload text NOT NULL,
    correlation_id uuid NOT NULL,
    status varchar(24) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING','PROCESSING','PROCESSED','FAILED')),
    attempts int NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    max_attempts int NOT NULL DEFAULT 5 CHECK (max_attempts BETWEEN 1 AND 20),
    next_attempt_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    last_error varchar(256),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    processed_at timestamptz
);
CREATE INDEX outbox_pending ON foundation.transactional_outbox(status, next_attempt_at) WHERE status IN ('PENDING','PROCESSING');

CREATE TABLE foundation.business_audit_events (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_id uuid,
    actor_kind varchar(24) NOT NULL CHECK (actor_kind IN ('HUMAN','GUEST','SERVICE','SYSTEM')),
    action varchar(64) NOT NULL,
    resource_type varchar(64) NOT NULL,
    resource_id uuid,
    reason varchar(256),
    correlation_id uuid NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT statement_timestamp()
);
CREATE INDEX business_audit_resource ON foundation.business_audit_events(resource_type, resource_id, occurred_at DESC);
CREATE INDEX business_audit_actor ON foundation.business_audit_events(actor_id, occurred_at DESC);

DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='municipal_app') THEN
        GRANT SELECT, INSERT, UPDATE ON foundation.idempotency_records, foundation.transactional_outbox TO municipal_app;
        GRANT SELECT, INSERT ON foundation.business_audit_events TO municipal_app;
    END IF;
END;
$$;
