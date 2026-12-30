SET LOCAL search_path = pg_catalog, foundation;

CREATE TABLE foundation.application_service_types (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    code varchar(64) NOT NULL,
    name_en varchar(128) NOT NULL,
    name_mr varchar(128) NOT NULL,
    name_hi varchar(128) NOT NULL,
    department_id uuid NOT NULL REFERENCES departments(id) ON DELETE RESTRICT,
    required_fields text NOT NULL DEFAULT '[]',
    required_document_types text NOT NULL DEFAULT '[]',
    active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    FOREIGN KEY (municipality_id, department_id) REFERENCES departments(municipality_id, id) ON DELETE RESTRICT,
    UNIQUE (municipality_id, code)
);

CREATE TABLE foundation.municipal_applications (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    public_ref varchar(32) NOT NULL UNIQUE,
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    service_type_id uuid NOT NULL REFERENCES application_service_types(id) ON DELETE RESTRICT,
    applicant_id uuid NOT NULL,
    department_id uuid NOT NULL REFERENCES departments(id) ON DELETE RESTRICT,
    assigned_officer_id uuid REFERENCES officer_profiles(id) ON DELETE RESTRICT,
    form_data text NOT NULL DEFAULT '{}',
    status varchar(32) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','CONFIRMED','SUBMITTED','UNDER_REVIEW','AWAITING_DOCUMENTS','APPROVED','REJECTED')),
    decision_reason varchar(256),
    decided_by uuid,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    submitted_at timestamptz,
    decided_at timestamptz
);
CREATE INDEX apps_by_applicant ON foundation.municipal_applications(applicant_id, created_at DESC);

CREATE TABLE foundation.application_history (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    application_id uuid NOT NULL REFERENCES municipal_applications(id) ON DELETE RESTRICT,
    actor_id uuid,
    action varchar(64) NOT NULL,
    previous_status varchar(32),
    new_status varchar(32),
    reason varchar(256),
    occurred_at timestamptz NOT NULL DEFAULT statement_timestamp()
);

CREATE TABLE foundation.documents (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id uuid NOT NULL,
    pipeline varchar(16) NOT NULL CHECK (pipeline IN ('GRIEVANCE','APPLICATION')),
    resource_id uuid NOT NULL,
    document_type varchar(64) NOT NULL,
    original_filename varchar(256) NOT NULL,
    storage_key varchar(256) NOT NULL UNIQUE,
    mime_type varchar(128) NOT NULL,
    size_bytes bigint NOT NULL CHECK (size_bytes > 0),
    sha256_digest varchar(64) NOT NULL CHECK (sha256_digest ~ '^[a-f0-9]{64}$'),
    upload_status varchar(24) NOT NULL CHECK (upload_status IN ('UPLOADED','QUARANTINED','VERIFIED','REJECTED')),
    retention_until timestamptz NOT NULL,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp()
);
CREATE INDEX docs_by_resource ON foundation.documents(pipeline, resource_id);

CREATE TABLE foundation.document_access_audit (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id uuid NOT NULL REFERENCES documents(id) ON DELETE RESTRICT,
    actor_id uuid NOT NULL,
    action varchar(24) NOT NULL CHECK (action IN ('UPLOAD','DOWNLOAD','VERIFY','REJECT')),
    occurred_at timestamptz NOT NULL DEFAULT statement_timestamp()
);

CREATE TABLE foundation.document_verifications (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id uuid NOT NULL REFERENCES documents(id) ON DELETE RESTRICT,
    application_id uuid REFERENCES municipal_applications(id) ON DELETE RESTRICT,
    ocr_extracted_json text,
    consistency_passed boolean,
    ai_recommendation varchar(32) CHECK (ai_recommendation IN ('RECOMMEND_APPROVE','RECOMMEND_REVIEW','RECOMMEND_REJECT')),
    human_decision varchar(32) CHECK (human_decision IN ('APPROVED','REJECTED','REPLACEMENT_REQUESTED')),
    decided_by uuid,
    decision_reason varchar(256),
    occurred_at timestamptz NOT NULL DEFAULT statement_timestamp()
);

DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='municipal_app') THEN
        GRANT SELECT, INSERT, UPDATE ON foundation.application_service_types, foundation.municipal_applications,
            foundation.documents, foundation.document_verifications TO municipal_app;
        GRANT SELECT, INSERT ON foundation.application_history, foundation.document_access_audit TO municipal_app;
    END IF;
END;
$$;
