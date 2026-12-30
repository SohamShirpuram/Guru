SET LOCAL search_path = pg_catalog, foundation;

CREATE TABLE foundation.trusted_devices (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    description varchar(48) NOT NULL CHECK (description IN ('Browser','Mobile','Other')),
    created_at timestamptz NOT NULL,
    UNIQUE (id,user_id)
);
CREATE INDEX devices_by_user ON foundation.trusted_devices(user_id);

CREATE TABLE foundation.user_sessions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    device_id uuid NOT NULL,
    status varchar NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','EXPIRED','REVOKED')),
    created_at timestamptz NOT NULL,
    authenticated_at timestamptz NOT NULL,
    last_activity timestamptz NOT NULL,
    last_refresh timestamptz,
    revoked_at timestamptz,
    reason varchar CHECK (reason IN ('IDLE','REUSE','LOGOUT','LOGOUT_ALL','DEVICE','INELIGIBLE')),
    remember_me boolean NOT NULL,
    method varchar NOT NULL CHECK (method IN ('PASSWORD','OTP','OIDC')),
    assurance varchar NOT NULL CHECK (assurance IN ('BASIC','MFA')),
    credential_version bigint NOT NULL CHECK (credential_version >= 0),
    UNIQUE (id,user_id),
    FOREIGN KEY (device_id,user_id) REFERENCES trusted_devices(id,user_id) ON DELETE RESTRICT,
    CHECK (authenticated_at <= created_at AND last_activity >= created_at),
    CHECK ((status='ACTIVE')=(revoked_at IS NULL) AND (status='ACTIVE')=(reason IS NULL))
);
CREATE INDEX sessions_by_owner ON foundation.user_sessions(user_id,status,last_activity);

CREATE FUNCTION foundation.guard_session() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog AS $$
BEGIN
    IF OLD.status <> 'ACTIVE' OR NEW.last_activity < OLD.last_activity
       OR NEW.last_activity >= OLD.last_activity + interval '15 minutes'
       OR (OLD.last_refresh IS NOT NULL AND (NEW.last_refresh IS NULL OR NEW.last_refresh < OLD.last_refresh))
       OR (to_jsonb(OLD) - ARRAY['status','reason','revoked_at','last_activity','last_refresh'])
          IS DISTINCT FROM (to_jsonb(NEW) - ARRAY['status','reason','revoked_at','last_activity','last_refresh']) THEN
        RAISE EXCEPTION 'Invalid session transition' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END;
$$;
REVOKE EXECUTE ON FUNCTION foundation.guard_session() FROM PUBLIC;
CREATE TRIGGER session_guard BEFORE UPDATE ON foundation.user_sessions
    FOR EACH ROW EXECUTE FUNCTION foundation.guard_session();

CREATE TABLE foundation.token_families (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    session_id uuid UNIQUE NOT NULL REFERENCES user_sessions(id) ON DELETE RESTRICT,
    revoked_at timestamptz
);
CREATE TABLE foundation.refresh_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id uuid NOT NULL REFERENCES token_families(id) ON DELETE RESTRICT,
    digest bytea UNIQUE NOT NULL CHECK (octet_length(digest)=32),
    issued_at timestamptz NOT NULL,
    consumed_at timestamptz,
    revoked_at timestamptz
);
CREATE UNIQUE INDEX one_live_refresh ON foundation.refresh_tokens(family_id)
    WHERE consumed_at IS NULL AND revoked_at IS NULL;
CREATE INDEX refresh_by_family ON foundation.refresh_tokens(family_id);

CREATE TABLE foundation.login_history (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL,
    session_id uuid UNIQUE NOT NULL,
    occurred_at timestamptz NOT NULL,
    FOREIGN KEY (session_id,user_id) REFERENCES user_sessions(id,user_id) ON DELETE RESTRICT
);
CREATE INDEX history_by_user ON foundation.login_history(user_id,occurred_at DESC);

CREATE TABLE foundation.signing_key_metadata (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    kid varchar UNIQUE NOT NULL CHECK (kid ~ '^[A-Za-z0-9_-]{1,64}$'),
    fingerprint bytea UNIQUE NOT NULL CHECK (octet_length(fingerprint)=32),
    registered_at timestamptz NOT NULL,
    retired_at timestamptz
);

CREATE TABLE foundation.security_events (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid REFERENCES users(id) ON DELETE RESTRICT,
    session_id uuid,
    occurred_at timestamptz NOT NULL,
    correlation_id uuid NOT NULL,
    reason varchar NOT NULL CHECK (reason IN ('CREATED','NEW_DEVICE','REFRESH','REUSE','IDLE','REVOKED',
        'LOGOUT','LOGOUT_ALL','DEVICE','INELIGIBLE','INVALID_JWT','KEY_ACTIVATED','SUSPICIOUS')),
    CHECK (session_id IS NULL OR user_id IS NOT NULL),
    FOREIGN KEY (session_id,user_id) REFERENCES user_sessions(id,user_id) ON DELETE RESTRICT
);
CREATE INDEX events_by_user ON foundation.security_events(user_id,occurred_at DESC);

DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='municipal_app') THEN
        GRANT SELECT,INSERT ON foundation.trusted_devices,foundation.user_sessions,foundation.token_families,
            foundation.refresh_tokens,foundation.login_history,foundation.signing_key_metadata TO municipal_app;
        GRANT INSERT ON foundation.security_events TO municipal_app;
        GRANT UPDATE(status,reason,revoked_at,last_activity,last_refresh) ON foundation.user_sessions TO municipal_app;
        GRANT UPDATE(revoked_at) ON foundation.token_families TO municipal_app;
        GRANT UPDATE(consumed_at,revoked_at) ON foundation.refresh_tokens TO municipal_app;
    END IF;
END;
$$;
