SET LOCAL search_path = pg_catalog, foundation;

CREATE TABLE foundation.severity_history (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    grievance_id uuid NOT NULL REFERENCES grievances(id) ON DELETE RESTRICT,
    previous_severity varchar(16),
    new_severity varchar(16) NOT NULL CHECK (new_severity IN ('MINOR','MODERATE','MAJOR','CRITICAL')),
    priority_score int NOT NULL CHECK (priority_score >= 0),
    source varchar(24) NOT NULL CHECK (source IN ('POLICY','AI_RECOMMENDED','OFFICER_OVERRIDE')),
    actor_id uuid,
    reason varchar(256) NOT NULL,
    sensitive_flag boolean NOT NULL DEFAULT false,
    critical_escalated boolean NOT NULL DEFAULT false,
    occurred_at timestamptz NOT NULL DEFAULT statement_timestamp()
);
CREATE INDEX severity_by_grievance ON foundation.severity_history(grievance_id, occurred_at DESC);

CREATE TABLE foundation.routing_history (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    grievance_id uuid NOT NULL REFERENCES grievances(id) ON DELETE RESTRICT,
    from_department_id uuid REFERENCES departments(id) ON DELETE RESTRICT,
    to_department_id uuid REFERENCES departments(id) ON DELETE RESTRICT,
    to_section_id uuid REFERENCES sub_departments(id) ON DELETE RESTRICT,
    routing_source varchar(24) NOT NULL CHECK (routing_source IN ('DETERMINISTIC','AI_VALIDATED','PENDING_REVIEW','REASSIGNMENT')),
    actor_id uuid,
    reason varchar(256) NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT statement_timestamp()
);
CREATE INDEX routing_by_grievance ON foundation.routing_history(grievance_id, occurred_at DESC);

CREATE TABLE foundation.complaint_queues (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    grievance_id uuid NOT NULL UNIQUE REFERENCES grievances(id) ON DELETE RESTRICT,
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    ward_id uuid NOT NULL REFERENCES wards(id) ON DELETE RESTRICT,
    department_id uuid NOT NULL REFERENCES departments(id) ON DELETE RESTRICT,
    lane_key varchar(128) NOT NULL,
    severity varchar(16) NOT NULL CHECK (severity IN ('MINOR','MODERATE','MAJOR','CRITICAL')),
    is_critical boolean NOT NULL DEFAULT false,
    queue_state varchar(24) NOT NULL DEFAULT 'WAITING' CHECK (queue_state IN ('WAITING','ACTIVE_PROCESSING','RELEASED','REMOVED')),
    position_seq bigserial NOT NULL,
    enqueued_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    activated_at timestamptz,
    released_at timestamptz,
    removal_reason varchar(256),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0)
);
CREATE UNIQUE INDEX one_active_ordinary_per_lane
    ON foundation.complaint_queues(lane_key)
    WHERE queue_state = 'ACTIVE_PROCESSING' AND is_critical = false;
CREATE INDEX queue_lane_fifo ON foundation.complaint_queues(lane_key, queue_state, position_seq);

DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='municipal_app') THEN
        GRANT SELECT, INSERT, UPDATE ON foundation.severity_history, foundation.routing_history,
            foundation.complaint_queues TO municipal_app;
        GRANT USAGE, SELECT ON SEQUENCE foundation.complaint_queues_position_seq_seq TO municipal_app;
    END IF;
END;
$$;
