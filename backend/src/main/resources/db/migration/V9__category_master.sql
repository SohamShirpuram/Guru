SET LOCAL search_path = pg_catalog, foundation;

CREATE TABLE foundation.department_responsibilities (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    department_id uuid NOT NULL REFERENCES departments(id) ON DELETE RESTRICT,
    code varchar(64) NOT NULL,
    description_en varchar(256) NOT NULL,
    description_mr varchar(256) NOT NULL,
    description_hi varchar(256) NOT NULL,
    active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    FOREIGN KEY (municipality_id, department_id) REFERENCES departments(municipality_id, id) ON DELETE RESTRICT,
    UNIQUE (municipality_id, department_id, code)
);

CREATE TABLE foundation.complaint_categories (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    parent_id uuid REFERENCES complaint_categories(id) ON DELETE RESTRICT,
    code varchar(64) NOT NULL,
    config_version int NOT NULL DEFAULT 1 CHECK (config_version >= 1),
    name_en varchar(128) NOT NULL,
    name_mr varchar(128) NOT NULL,
    name_hi varchar(128) NOT NULL,
    default_department_id uuid NOT NULL REFERENCES departments(id) ON DELETE RESTRICT,
    default_section_id uuid REFERENCES sub_departments(id) ON DELETE RESTRICT,
    default_severity varchar(16) NOT NULL CHECK (default_severity IN ('MINOR','MODERATE','MAJOR','CRITICAL')),
    guest_eligible boolean NOT NULL DEFAULT false,
    required_fields text NOT NULL DEFAULT '[]',
    required_evidence text NOT NULL DEFAULT '[]',
    document_requirements text NOT NULL DEFAULT '[]',
    sla_hours int NOT NULL DEFAULT 72 CHECK (sla_hours > 0),
    escalation_hours int NOT NULL DEFAULT 48 CHECK (escalation_hours > 0),
    active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    FOREIGN KEY (municipality_id, default_department_id) REFERENCES departments(municipality_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (default_department_id, default_section_id) REFERENCES sub_departments(department_id, id) ON DELETE RESTRICT,
    UNIQUE (municipality_id, code, config_version),
    UNIQUE (municipality_id, id)
);
CREATE INDEX categories_by_muni ON foundation.complaint_categories(municipality_id, active, code);

CREATE TABLE foundation.category_wards (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    category_id uuid NOT NULL REFERENCES complaint_categories(id) ON DELETE RESTRICT,
    ward_id uuid NOT NULL REFERENCES wards(id) ON DELETE RESTRICT,
    FOREIGN KEY (municipality_id, category_id) REFERENCES complaint_categories(municipality_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (municipality_id, ward_id) REFERENCES wards(municipality_id, id) ON DELETE RESTRICT,
    UNIQUE (category_id, ward_id)
);

DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='municipal_app') THEN
        GRANT SELECT, INSERT, UPDATE ON foundation.department_responsibilities,
            foundation.complaint_categories, foundation.category_wards TO municipal_app;
    END IF;
END;
$$;
