SET LOCAL search_path = pg_catalog, foundation;

CREATE TABLE foundation.guru_conversations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id uuid NOT NULL,
    owner_kind varchar(16) NOT NULL CHECK (owner_kind IN ('CITIZEN','GUEST')),
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    language varchar(8) NOT NULL DEFAULT 'EN' CHECK (language IN ('EN','MR','HI')),
    mode varchar(24) NOT NULL DEFAULT 'GURU_PREPARES' CHECK (mode IN ('GURU_PREPARES','MANUAL')),
    status varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','COMPLETED','EXPIRED')),
    extracted_json text NOT NULL DEFAULT '{}',
    missing_fields text NOT NULL DEFAULT '[]',
    last_correlation_id uuid,
    expires_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp()
);
CREATE INDEX conv_by_owner ON foundation.guru_conversations(owner_id, status, expires_at);

CREATE TABLE foundation.guru_messages (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id uuid NOT NULL REFERENCES guru_conversations(id) ON DELETE RESTRICT,
    sender varchar(16) NOT NULL CHECK (sender IN ('USER','GURU','SYSTEM')),
    input_type varchar(24) NOT NULL DEFAULT 'TEXT' CHECK (input_type IN ('TEXT','VOICE_TRANSCRIPT')),
    content text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp()
);
CREATE INDEX messages_by_conv ON foundation.guru_messages(conversation_id, created_at);

CREATE TABLE foundation.complaint_drafts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id uuid NOT NULL,
    owner_kind varchar(16) NOT NULL CHECK (owner_kind IN ('CITIZEN','GUEST')),
    conversation_id uuid REFERENCES guru_conversations(id) ON DELETE RESTRICT,
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    ward_id uuid REFERENCES wards(id) ON DELETE RESTRICT,
    category_id uuid REFERENCES complaint_categories(id) ON DELETE RESTRICT,
    subcategory_id uuid REFERENCES complaint_categories(id) ON DELETE RESTRICT,
    title varchar(200) NOT NULL,
    description text NOT NULL,
    location_text varchar(512),
    language varchar(8) NOT NULL DEFAULT 'EN' CHECK (language IN ('EN','MR','HI')),
    ai_suggested boolean NOT NULL DEFAULT false,
    severity varchar(16) NOT NULL DEFAULT 'MINOR' CHECK (severity IN ('MINOR','MODERATE','MAJOR','CRITICAL')),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    status varchar(24) NOT NULL DEFAULT 'EDITING' CHECK (status IN ('EDITING','CONFIRMED','SUBMITTED','EXPIRED')),
    confirmed_version bigint,
    confirmed_at timestamptz,
    submitted_grievance_id uuid,
    expires_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    FOREIGN KEY (municipality_id, ward_id) REFERENCES wards(municipality_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (municipality_id, category_id) REFERENCES complaint_categories(municipality_id, id) ON DELETE RESTRICT
);
CREATE INDEX drafts_by_owner ON foundation.complaint_drafts(owner_id, status);

CREATE TABLE foundation.grievances (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    public_ref varchar(32) NOT NULL UNIQUE,
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    ward_id uuid NOT NULL REFERENCES wards(id) ON DELETE RESTRICT,
    category_id uuid NOT NULL REFERENCES complaint_categories(id) ON DELETE RESTRICT,
    subcategory_id uuid REFERENCES complaint_categories(id) ON DELETE RESTRICT,
    owner_id uuid NOT NULL,
    owner_kind varchar(16) NOT NULL CHECK (owner_kind IN ('CITIZEN','GUEST')),
    guest_token_hash varchar(64),
    title varchar(200) NOT NULL,
    description text NOT NULL,
    intake_channel varchar(24) NOT NULL CHECK (intake_channel IN ('TEXT','VOICE_TRANSCRIPT','MANUAL','GURU_CHAT')),
    language varchar(8) NOT NULL DEFAULT 'EN' CHECK (language IN ('EN','MR','HI')),
    location_text varchar(512),
    latitude double precision,
    longitude double precision,
    evidence_refs text NOT NULL DEFAULT '[]',
    severity varchar(16) NOT NULL CHECK (severity IN ('MINOR','MODERATE','MAJOR','CRITICAL')),
    status varchar(32) NOT NULL DEFAULT 'SUBMITTED',
    department_id uuid REFERENCES departments(id) ON DELETE RESTRICT,
    section_id uuid REFERENCES sub_departments(id) ON DELETE RESTRICT,
    assigned_officer_id uuid REFERENCES officer_profiles(id) ON DELETE RESTRICT,
    confirmed_draft_id uuid REFERENCES complaint_drafts(id) ON DELETE RESTRICT,
    confirmed_draft_version bigint,
    soft_deleted boolean NOT NULL DEFAULT false,
    delete_reason varchar(256),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    submitted_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    FOREIGN KEY (municipality_id, ward_id) REFERENCES wards(municipality_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (municipality_id, category_id) REFERENCES complaint_categories(municipality_id, id) ON DELETE RESTRICT
);
CREATE INDEX grievances_by_owner ON foundation.grievances(owner_id, created_at DESC);
CREATE INDEX grievances_by_muni_status ON foundation.grievances(municipality_id, status, created_at DESC);

CREATE TABLE foundation.grievance_history (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    grievance_id uuid NOT NULL REFERENCES grievances(id) ON DELETE RESTRICT,
    actor_id uuid,
    actor_kind varchar(24) NOT NULL CHECK (actor_kind IN ('CITIZEN','GUEST','OFFICER','ADMIN','SYSTEM','AI')),
    action varchar(64) NOT NULL,
    previous_status varchar(32),
    new_status varchar(32),
    reason varchar(256),
    snapshot text,
    correlation_id uuid NOT NULL,
    occurred_at timestamptz NOT NULL DEFAULT statement_timestamp()
);
CREATE INDEX grievance_history_idx ON foundation.grievance_history(grievance_id, occurred_at DESC);

DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='municipal_app') THEN
        GRANT SELECT, INSERT, UPDATE ON foundation.guru_conversations, foundation.guru_messages,
            foundation.complaint_drafts, foundation.grievances TO municipal_app;
        GRANT SELECT, INSERT ON foundation.grievance_history TO municipal_app;
    END IF;
END;
$$;
