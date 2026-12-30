SET LOCAL search_path = pg_catalog, foundation;

CREATE TABLE foundation.duplicate_flags (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    grievance_id uuid NOT NULL REFERENCES grievances(id) ON DELETE RESTRICT,
    candidate_grievance_id uuid REFERENCES grievances(id) ON DELETE RESTRICT,
    flag_type varchar(24) NOT NULL CHECK (flag_type IN ('EXACT_DUPLICATE','SIMILAR_CANDIDATE','SPAM_CANDIDATE')),
    similarity_score double precision NOT NULL CHECK (similarity_score BETWEEN 0.0 AND 1.0),
    source varchar(16) NOT NULL CHECK (source IN ('RULE','AI')),
    review_status varchar(24) NOT NULL DEFAULT 'PENDING_REVIEW' CHECK (review_status IN ('PENDING_REVIEW','CONFIRMED_DUPLICATE','DISMISSED')),
    reviewed_by uuid,
    review_reason varchar(256),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    reviewed_at timestamptz
);
CREATE INDEX dup_flags_by_grievance ON foundation.duplicate_flags(grievance_id, review_status);

CREATE TABLE foundation.grievance_notes (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    grievance_id uuid NOT NULL REFERENCES grievances(id) ON DELETE RESTRICT,
    author_id uuid NOT NULL,
    visibility varchar(24) NOT NULL CHECK (visibility IN ('INTERNAL','CITIZEN_VISIBLE')),
    content text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp()
);
CREATE INDEX notes_by_grievance ON foundation.grievance_notes(grievance_id, visibility, created_at);

CREATE TABLE foundation.sla_holidays (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    holiday_date date NOT NULL,
    description varchar(128) NOT NULL,
    UNIQUE (municipality_id, holiday_date)
);

CREATE TABLE foundation.sla_records (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    grievance_id uuid NOT NULL UNIQUE REFERENCES grievances(id) ON DELETE RESTRICT,
    sla_hours int NOT NULL CHECK (sla_hours > 0),
    escalation_hours int NOT NULL CHECK (escalation_hours > 0),
    started_at timestamptz NOT NULL,
    due_at timestamptz NOT NULL,
    escalation_at timestamptz NOT NULL,
    paused_at timestamptz,
    accumulated_pause_seconds bigint NOT NULL DEFAULT 0 CHECK (accumulated_pause_seconds >= 0),
    breached boolean NOT NULL DEFAULT false,
    escalated boolean NOT NULL DEFAULT false,
    resolved_at timestamptz,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0)
);
CREATE INDEX sla_due_idx ON foundation.sla_records(breached, escalated, due_at);

DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='municipal_app') THEN
        GRANT SELECT, INSERT, UPDATE ON foundation.duplicate_flags, foundation.grievance_notes,
            foundation.sla_holidays, foundation.sla_records TO municipal_app;
    END IF;
END;
$$;
