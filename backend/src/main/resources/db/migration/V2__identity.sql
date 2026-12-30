SET LOCAL search_path = pg_catalog, foundation;

-- Immutable keys and bindings. Allow only listed lifecycle fields and a single version step.
CREATE FUNCTION foundation.guard_identity() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog AS $$
BEGIN
    IF TG_OP='DELETE' THEN
        RAISE EXCEPTION 'History is append only' USING ERRCODE='23514';
    END IF;
    IF (to_jsonb(NEW) - TG_ARGV - ARRAY['updated_at','version','admin_owner','citizen_owner'])
        IS DISTINCT FROM (to_jsonb(OLD) - TG_ARGV - ARRAY['updated_at','version','admin_owner','citizen_owner'])
        OR NEW.version <> OLD.version + 1 OR TG_TABLE_NAME='account_status_history' THEN
        RAISE EXCEPTION 'Invalid identity update' USING ERRCODE='23514';
    END IF;
    NEW.updated_at := clock_timestamp();
    IF TG_TABLE_NAME='account_invitations' THEN
        IF OLD.consumed_at IS NOT NULL OR NEW.consumed_at IS NULL OR OLD.expires_at <= NEW.updated_at THEN
            RAISE EXCEPTION 'Invitation unavailable' USING ERRCODE='23514';
        END IF;
        NEW.consumed_at := NEW.updated_at;
    ELSIF TG_TABLE_NAME='user_contacts' THEN
        IF OLD.verified_at IS NOT NULL OR NEW.verified_at IS NULL OR OLD.expires_at <= NEW.updated_at THEN
            RAISE EXCEPTION 'Invalid contact transition' USING ERRCODE='23514';
        END IF;
        NEW.verified_at := NEW.updated_at;
    ELSIF TG_TABLE_NAME='service_accounts' THEN
        IF OLD.status='REVOKED' OR NEW.credential_version <> OLD.credential_version +
            (NEW.secret_digest IS DISTINCT FROM OLD.secret_digest)::integer THEN
            RAISE EXCEPTION 'Invalid service rotation' USING ERRCODE='23514';
        END IF;
    ELSIF TG_TABLE_NAME='users' THEN
        IF NEW.credential_version < OLD.credential_version THEN
            RAISE EXCEPTION 'Invalid credential version' USING ERRCODE='23514';
        END IF;
    END IF;
    RETURN NEW;
END;
$$;
REVOKE EXECUTE ON FUNCTION foundation.guard_identity() FROM PUBLIC;

CREATE TABLE foundation.users (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    status varchar NOT NULL DEFAULT 'PENDING_ACTIVATION' CHECK (status IN ('PENDING_ACTIVATION','ACTIVE','TEMPORARILY_LOCKED','VERIFICATION_REQUIRED','SUSPENDED','DEACTIVATED')),
    credential_version bigint NOT NULL DEFAULT 0 CHECK (credential_version >= 0)
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.users
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('status','credential_version');

CREATE TABLE foundation.user_credentials (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    user_id uuid NOT NULL UNIQUE REFERENCES users(id) ON DELETE RESTRICT,
    password_hash varchar NOT NULL CHECK (password_hash ~ '^\$argon2id\$v=19\$m=[1-9][0-9]*,t=[1-9][0-9]*,p=[1-9][0-9]*\$[A-Za-z0-9+/]{22,}\$[A-Za-z0-9+/]{43,}$')
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.user_credentials
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('password_hash');

CREATE TABLE foundation.user_contacts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    kind varchar NOT NULL CHECK (kind IN ('EMAIL','MOBILE')),
    display_value varchar NOT NULL,
    identifier varchar NOT NULL,
    verified_at timestamptz,
    expires_at timestamptz,
    CHECK ((verified_at IS NULL AND expires_at IS NOT NULL AND expires_at > created_at AND expires_at <= created_at + interval '24 hours')
        OR (verified_at IS NOT NULL AND expires_at IS NULL AND verified_at >= created_at)),
    CHECK (CASE WHEN kind='EMAIL' THEN identifier = lower(display_value COLLATE "C")
        AND length(identifier) <= 254 AND length(split_part(identifier,'@',1)) <= 64
        AND identifier ~ '^[a-z0-9_%+-]+(\.[a-z0-9_%+-]+)*@[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)*\.[a-z]{2,63}$'
        ELSE display_value = identifier AND identifier ~ '^\+[1-9][0-9]{7,14}$'
        AND (identifier NOT LIKE '+91%' OR identifier ~ '^\+91[6-9][0-9]{9}$') END)
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.user_contacts
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('verified_at','expires_at');

CREATE TABLE foundation.external_identities (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    provider varchar NOT NULL CHECK (provider ~ '^[a-z0-9._-]+$'),
    issuer varchar NOT NULL CHECK (issuer ~ '^https://[^[:space:]]+$' AND length(issuer)<=512),
    subject varchar NOT NULL CHECK (length(subject) BETWEEN 1 AND 255 AND btrim(subject)<>''),
    UNIQUE (issuer, subject)
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.external_identities
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('updated_at');

CREATE TABLE foundation.citizen_profiles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    user_id uuid NOT NULL UNIQUE REFERENCES users(id) ON DELETE RESTRICT
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.citizen_profiles
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('updated_at');

CREATE TABLE foundation.admin_profiles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    user_id uuid NOT NULL UNIQUE REFERENCES users(id) ON DELETE RESTRICT,
    code varchar NOT NULL CHECK (code ~ '^[A-Z0-9][A-Z0-9_-]{0,63}$') UNIQUE
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.admin_profiles
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('updated_at');

CREATE TABLE foundation.officer_profiles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    user_id uuid NOT NULL UNIQUE REFERENCES users(id) ON DELETE RESTRICT,
    code varchar NOT NULL CHECK (code ~ '^[A-Z0-9][A-Z0-9_-]{0,63}$') UNIQUE,
    UNIQUE (id, user_id)
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.officer_profiles
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('updated_at');

CREATE TABLE foundation.municipalities (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    code varchar NOT NULL CHECK (code ~ '^[A-Z0-9][A-Z0-9_-]{0,63}$') UNIQUE,
    name varchar NOT NULL CHECK (btrim(name) <> '')
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.municipalities
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('name');

CREATE TABLE foundation.departments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    code varchar NOT NULL CHECK (code ~ '^[A-Z0-9][A-Z0-9_-]{0,63}$') UNIQUE,
    name varchar NOT NULL CHECK (btrim(name) <> ''),
    UNIQUE (municipality_id, id)
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.departments
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('name');

CREATE TABLE foundation.sub_departments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    department_id uuid NOT NULL REFERENCES departments(id) ON DELETE RESTRICT,
    code varchar NOT NULL CHECK (code ~ '^[A-Z0-9][A-Z0-9_-]{0,63}$') UNIQUE,
    name varchar NOT NULL CHECK (btrim(name) <> ''),
    UNIQUE (department_id, id)
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.sub_departments
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('name');

CREATE TABLE foundation.wards (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    code varchar NOT NULL CHECK (code ~ '^[A-Z0-9][A-Z0-9_-]{0,63}$'),
    name varchar NOT NULL CHECK (btrim(name) <> ''),
    UNIQUE (municipality_id, code),
    UNIQUE (municipality_id, id)
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.wards
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('name');

CREATE TABLE foundation.officer_assignments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    officer_id uuid NOT NULL REFERENCES officer_profiles(id) ON DELETE RESTRICT,
    municipality_id uuid NOT NULL REFERENCES municipalities(id) ON DELETE RESTRICT,
    department_id uuid NOT NULL REFERENCES departments(id) ON DELETE RESTRICT,
    section_id uuid REFERENCES sub_departments(id) ON DELETE RESTRICT,
    ward_id uuid REFERENCES wards(id) ON DELETE RESTRICT,
    scope varchar NOT NULL CHECK (scope IN ('SELF','SECTION','DEPARTMENT','MUNICIPAL','GLOBAL')),
    CHECK ((scope='SECTION' AND section_id IS NOT NULL) OR (scope='DEPARTMENT' AND section_id IS NULL)),
    FOREIGN KEY (municipality_id, department_id) REFERENCES departments(municipality_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (department_id, section_id) REFERENCES sub_departments(department_id, id) ON DELETE RESTRICT,
    FOREIGN KEY (municipality_id, ward_id) REFERENCES wards(municipality_id, id) ON DELETE RESTRICT,
    UNIQUE NULLS NOT DISTINCT (officer_id, department_id, section_id, ward_id),
    UNIQUE (id, officer_id, scope)
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.officer_assignments
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('updated_at');

CREATE TABLE foundation.roles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    code varchar NOT NULL UNIQUE CHECK (code IN ('CITIZEN','OFFICER','SECTION_HEAD','DEPARTMENT_HEAD','MUNICIPAL_ADMIN','SECURITY_ADMIN','SUPER_ADMIN')),
    scope varchar NOT NULL CHECK (scope IN ('SELF','SECTION','DEPARTMENT','MUNICIPAL','GLOBAL')),
    CHECK ((code,scope) IN (('CITIZEN','SELF'), ('OFFICER','SECTION'), ('SECTION_HEAD','SECTION'), ('DEPARTMENT_HEAD','DEPARTMENT'), ('MUNICIPAL_ADMIN','MUNICIPAL'), ('SECURITY_ADMIN','MUNICIPAL'), ('SUPER_ADMIN','GLOBAL'))),
    UNIQUE (id, scope)
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.roles
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('updated_at');

CREATE TABLE foundation.permissions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    code varchar NOT NULL UNIQUE CHECK (code ~ '^identity:[a-z_]+$')
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.permissions
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('updated_at');

CREATE TABLE foundation.role_permissions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    role_id uuid NOT NULL REFERENCES roles(id) ON DELETE RESTRICT,
    permission_id uuid NOT NULL REFERENCES permissions(id) ON DELETE RESTRICT,
    UNIQUE (role_id, permission_id)
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.role_permissions
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('updated_at');

CREATE TABLE foundation.user_role_assignments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    role_id uuid NOT NULL REFERENCES roles(id) ON DELETE RESTRICT,
    scope varchar NOT NULL CHECK (scope IN ('SELF','SECTION','DEPARTMENT','MUNICIPAL','GLOBAL')),
    municipality_id uuid REFERENCES municipalities(id) ON DELETE RESTRICT,
    officer_id uuid REFERENCES officer_profiles(id) ON DELETE RESTRICT,
    assignment_id uuid REFERENCES officer_assignments(id) ON DELETE RESTRICT,
    FOREIGN KEY (role_id, scope) REFERENCES roles(id, scope) ON DELETE RESTRICT,
    FOREIGN KEY (officer_id, user_id) REFERENCES officer_profiles(id, user_id) ON DELETE RESTRICT,
    FOREIGN KEY (assignment_id, officer_id, scope) REFERENCES officer_assignments(id, officer_id, scope) ON DELETE RESTRICT,
    CHECK ((scope='MUNICIPAL')=(municipality_id IS NOT NULL)
        AND (scope IN ('SECTION','DEPARTMENT'))=(assignment_id IS NOT NULL)
        AND (assignment_id IS NULL)=(officer_id IS NULL)),
    admin_owner uuid GENERATED ALWAYS AS (CASE WHEN scope IN ('GLOBAL','MUNICIPAL') THEN user_id END) STORED REFERENCES admin_profiles(user_id) ON DELETE RESTRICT,
    citizen_owner uuid GENERATED ALWAYS AS (CASE WHEN scope='SELF' THEN user_id END) STORED REFERENCES citizen_profiles(user_id) ON DELETE RESTRICT,
    UNIQUE NULLS NOT DISTINCT (user_id,role_id,municipality_id,assignment_id)
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.user_role_assignments
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('updated_at');

CREATE TABLE foundation.account_invitations (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    invited_by uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    token_digest varchar NOT NULL UNIQUE CHECK (token_digest ~ '^[a-f0-9]{64}$'),
    expires_at timestamptz NOT NULL,
    consumed_at timestamptz,
    CHECK (expires_at > created_at AND (consumed_at IS NULL OR (consumed_at >= created_at AND consumed_at < expires_at)))
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.account_invitations
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('consumed_at');

CREATE TABLE foundation.account_status_history (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    actor_id uuid REFERENCES users(id) ON DELETE RESTRICT,
    previous_status varchar CHECK (previous_status IN ('PENDING_ACTIVATION','ACTIVE','TEMPORARILY_LOCKED','VERIFICATION_REQUIRED','SUSPENDED','DEACTIVATED')),
    new_status varchar NOT NULL CHECK (new_status IN ('PENDING_ACTIVATION','ACTIVE','TEMPORARILY_LOCKED','VERIFICATION_REQUIRED','SUSPENDED','DEACTIVATED')),
    reason_code varchar NOT NULL CHECK (reason_code ~ '^[A-Z0-9_]{1,64}$'),
    CHECK (previous_status IS DISTINCT FROM new_status)
);
CREATE TRIGGER protect_binding BEFORE UPDATE OR DELETE ON foundation.account_status_history
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('updated_at');

CREATE TABLE foundation.service_accounts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    code varchar NOT NULL CHECK (code ~ '^[A-Z0-9][A-Z0-9_-]{0,63}$') UNIQUE,
    audience varchar NOT NULL CHECK (audience IN ('GURU_API','JANA_CALLBACK')),
    status varchar NOT NULL DEFAULT 'INACTIVE' CHECK (status IN ('INACTIVE','ACTIVE','SUSPENDED','REVOKED')),
    secret_digest varchar UNIQUE CHECK (secret_digest ~ '^[a-f0-9]{64}$'),
    credential_version bigint NOT NULL DEFAULT 0 CHECK (credential_version >= 0),
    CHECK (status <> 'ACTIVE' OR secret_digest IS NOT NULL),
    UNIQUE (id,audience)
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.service_accounts
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('status','secret_digest','credential_version');

CREATE TABLE foundation.service_permissions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    service_id uuid NOT NULL REFERENCES service_accounts(id) ON DELETE RESTRICT,
    audience varchar NOT NULL CHECK (audience IN ('GURU_API','JANA_CALLBACK')),
    permission varchar NOT NULL,
    FOREIGN KEY (service_id,audience) REFERENCES service_accounts(id,audience) ON DELETE RESTRICT,
    CHECK ((audience='JANA_CALLBACK' AND permission='ai:result:return') OR
        (audience='GURU_API' AND permission IN ('ai:grievance:analyze','ai:grievance:classify','ai:grievance:summarize',
        'ai:document:ocr','ai:document:extract','ai:document:check','ai:speech:transcribe','ai:knowledge:retrieve','ai:workflow:assess'))),
    UNIQUE (service_id,permission)
);
CREATE TRIGGER protect_binding BEFORE UPDATE ON foundation.service_permissions
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_identity('updated_at');

CREATE UNIQUE INDEX verified_identifier ON foundation.user_contacts(kind,identifier) WHERE verified_at IS NOT NULL;
CREATE INDEX contact_owner ON foundation.user_contacts(user_id);
CREATE INDEX claim_expiry ON foundation.user_contacts(expires_at) WHERE verified_at IS NULL;
CREATE INDEX provider_owner ON foundation.external_identities(user_id);
CREATE INDEX jurisdiction ON foundation.officer_assignments(municipality_id,department_id,section_id,ward_id);
CREATE INDEX assignment_grants ON foundation.user_role_assignments(assignment_id);
CREATE INDEX invitation_owner ON foundation.account_invitations(user_id,expires_at);
CREATE INDEX status_timeline ON foundation.account_status_history(user_id,created_at DESC);

-- Local bootstrap role is provisioned outside Flyway. Testcontainers may use only its owner.
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='municipal_app') THEN
        GRANT SELECT ON foundation.roles, foundation.permissions, foundation.role_permissions,
            foundation.municipalities, foundation.departments, foundation.sub_departments, foundation.wards,
            foundation.officer_profiles, foundation.admin_profiles, foundation.citizen_profiles,
            foundation.officer_assignments, foundation.user_role_assignments TO municipal_app;
        GRANT SELECT, INSERT ON foundation.users, foundation.user_contacts, foundation.account_status_history TO municipal_app;
        GRANT UPDATE (status,version) ON foundation.users TO municipal_app;
    END IF;
END;
$$;
