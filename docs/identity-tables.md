# PostgreSQL foundation schema

### users

```sql
CREATE TABLE foundation.users (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    status varchar NOT NULL DEFAULT 'PENDING_ACTIVATION' CHECK (status IN ('PENDING_ACTIVATION','ACTIVE','TEMPORARILY_LOCKED','VERIFICATION_REQUIRED','SUSPENDED','DEACTIVATED')),
    credential_version bigint NOT NULL DEFAULT 0 CHECK (credential_version >= 0)
);
```

### user_credentials

```sql
CREATE TABLE foundation.user_credentials (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    user_id uuid NOT NULL UNIQUE REFERENCES users(id) ON DELETE RESTRICT,
    password_hash varchar NOT NULL CHECK (password_hash ~ '^\$argon2id\$v=19\$m=[1-9][0-9]*,t=[1-9][0-9]*,p=[1-9][0-9]*\$[A-Za-z0-9+/]{22,}\$[A-Za-z0-9+/]{43,}$')
);
```

### user_contacts

```sql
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
```

### external_identities

```sql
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
```

### citizen_profiles

```sql
CREATE TABLE foundation.citizen_profiles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    user_id uuid NOT NULL UNIQUE REFERENCES users(id) ON DELETE RESTRICT
);
```

### admin_profiles

```sql
CREATE TABLE foundation.admin_profiles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    user_id uuid NOT NULL UNIQUE REFERENCES users(id) ON DELETE RESTRICT,
    code varchar NOT NULL CHECK (code ~ '^[A-Z0-9][A-Z0-9_-]{0,63}$') UNIQUE
);
```

### officer_profiles

```sql
CREATE TABLE foundation.officer_profiles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    user_id uuid NOT NULL UNIQUE REFERENCES users(id) ON DELETE RESTRICT,
    code varchar NOT NULL CHECK (code ~ '^[A-Z0-9][A-Z0-9_-]{0,63}$') UNIQUE,
    UNIQUE (id, user_id)
);
```

### municipalities

```sql
CREATE TABLE foundation.municipalities (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    code varchar NOT NULL CHECK (code ~ '^[A-Z0-9][A-Z0-9_-]{0,63}$') UNIQUE,
    name varchar NOT NULL CHECK (btrim(name) <> '')
);
```

### departments

```sql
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
```

### sub_departments

```sql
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
```

### wards

```sql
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
```

### officer_assignments

```sql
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
```

### roles

```sql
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
```

### permissions

```sql
CREATE TABLE foundation.permissions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    code varchar NOT NULL UNIQUE CHECK (code ~ '^identity:[a-z_]+$')
);
```

### role_permissions

```sql
CREATE TABLE foundation.role_permissions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    role_id uuid NOT NULL REFERENCES roles(id) ON DELETE RESTRICT,
    permission_id uuid NOT NULL REFERENCES permissions(id) ON DELETE RESTRICT,
    UNIQUE (role_id, permission_id)
);
```

### user_role_assignments

```sql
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
```

### account_invitations

```sql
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
```

### account_status_history

```sql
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
```

### service_accounts

```sql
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
```

### service_permissions

```sql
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
```

### Additional indexes

```sql
CREATE UNIQUE INDEX verified_identifier ON foundation.user_contacts(kind,identifier) WHERE verified_at IS NOT NULL;
CREATE INDEX contact_owner ON foundation.user_contacts(user_id);
CREATE INDEX claim_expiry ON foundation.user_contacts(expires_at) WHERE verified_at IS NULL;
CREATE INDEX provider_owner ON foundation.external_identities(user_id);
CREATE INDEX jurisdiction ON foundation.officer_assignments(municipality_id,department_id,section_id,ward_id);
CREATE INDEX assignment_grants ON foundation.user_role_assignments(assignment_id);
CREATE INDEX invitation_owner ON foundation.account_invitations(user_id,expires_at);
CREATE INDEX status_timeline ON foundation.account_status_history(user_id,created_at DESC);
CREATE UNIQUE INDEX one_initial_status ON foundation.account_status_history(user_id)
    WHERE previous_status IS NULL;
```
