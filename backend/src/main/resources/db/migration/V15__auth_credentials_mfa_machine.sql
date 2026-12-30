SET LOCAL search_path = pg_catalog, foundation;

CREATE TABLE foundation.password_reset_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    token_digest varchar(64) NOT NULL UNIQUE CHECK (token_digest ~ '^[a-f0-9]{64}$'),
    expires_at timestamptz NOT NULL,
    consumed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp()
);
CREATE INDEX pwd_reset_by_user ON foundation.password_reset_tokens(user_id, expires_at);

CREATE TABLE foundation.mfa_totp_enrollments (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL UNIQUE REFERENCES users(id) ON DELETE RESTRICT,
    encrypted_secret text NOT NULL,
    enabled boolean NOT NULL DEFAULT false,
    confirmed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp()
);

CREATE TABLE foundation.mfa_recovery_codes (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    code_digest varchar(64) NOT NULL CHECK (code_digest ~ '^[a-f0-9]{64}$'),
    consumed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp(),
    UNIQUE (user_id, code_digest)
);

CREATE TABLE foundation.webauthn_credentials (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    credential_id varchar(512) NOT NULL UNIQUE,
    public_key_spki text NOT NULL,
    algorithm varchar(16) NOT NULL CHECK (algorithm IN ('ES256','RS256')),
    sign_count bigint NOT NULL DEFAULT 0 CHECK (sign_count >= 0),
    rp_id varchar(255) NOT NULL,
    label varchar(64) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp()
);
CREATE INDEX webauthn_by_user ON foundation.webauthn_credentials(user_id);

CREATE TABLE foundation.webauthn_challenges (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid REFERENCES users(id) ON DELETE RESTRICT,
    challenge_b64 varchar(128) NOT NULL UNIQUE,
    purpose varchar(16) NOT NULL CHECK (purpose IN ('REGISTER','ASSERT')),
    expires_at timestamptz NOT NULL,
    consumed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp()
);

CREATE TABLE foundation.guest_sessions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    guest_id uuid NOT NULL UNIQUE,
    token_hash varchar(64) NOT NULL UNIQUE CHECK (token_hash ~ '^[a-f0-9]{64}$'),
    expires_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL DEFAULT statement_timestamp()
);

-- Controlled SECURITY DEFINER auth functions (preserving guard_identity triggers & municipal_app least-privilege).
CREATE FUNCTION foundation.verify_service_secret(p_code varchar, p_digest varchar)
RETURNS TABLE(service_id uuid, audience varchar, status varchar, credential_version bigint)
LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, foundation AS $$
    SELECT id, audience, status, credential_version
    FROM foundation.service_accounts
    WHERE code = p_code AND secret_digest = p_digest AND status = 'ACTIVE';
$$;
REVOKE ALL ON FUNCTION foundation.verify_service_secret(varchar, varchar) FROM PUBLIC;

CREATE FUNCTION foundation.activate_user_account(p_user_id uuid, p_reason varchar)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, foundation AS $$
DECLARE
    v_prev varchar;
BEGIN
    SELECT status INTO v_prev FROM foundation.users WHERE id = p_user_id;
    IF v_prev IS DISTINCT FROM 'ACTIVE' THEN
        UPDATE foundation.users SET status = 'ACTIVE', version = version + 1 WHERE id = p_user_id;
        INSERT INTO foundation.account_status_history(user_id, previous_status, new_status, reason_code)
        VALUES (p_user_id, v_prev, 'ACTIVE', p_reason);
    END IF;
END;
$$;
REVOKE ALL ON FUNCTION foundation.activate_user_account(uuid, varchar) FROM PUBLIC;

CREATE FUNCTION foundation.verify_user_contact(p_user_id uuid, p_identifier varchar, p_verified_at timestamptz)
RETURNS void LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, foundation AS $$
    UPDATE foundation.user_contacts
    SET verified_at = p_verified_at, expires_at = NULL, version = version + 1
    WHERE user_id = p_user_id AND identifier = p_identifier AND verified_at IS NULL;
$$;
REVOKE ALL ON FUNCTION foundation.verify_user_contact(uuid, varchar, timestamptz) FROM PUBLIC;

CREATE FUNCTION foundation.upsert_user_credential(p_user_id uuid, p_hash varchar)
RETURNS void LANGUAGE plpgsql SECURITY DEFINER SET search_path = pg_catalog, foundation AS $$
BEGIN
    IF EXISTS (SELECT 1 FROM foundation.user_credentials WHERE user_id = p_user_id) THEN
        UPDATE foundation.user_credentials SET password_hash = p_hash, version = version + 1 WHERE user_id = p_user_id;
    ELSE
        INSERT INTO foundation.user_credentials(user_id, password_hash) VALUES (p_user_id, p_hash);
    END IF;
    UPDATE foundation.users SET credential_version = credential_version + 1, version = version + 1 WHERE id = p_user_id;
END;
$$;
REVOKE ALL ON FUNCTION foundation.upsert_user_credential(uuid, varchar) FROM PUBLIC;

CREATE FUNCTION foundation.get_user_password_hash(p_email varchar)
RETURNS TABLE(user_id uuid, status varchar, credential_version bigint, password_hash varchar)
LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, foundation AS $$
    SELECT u.id, u.status, u.credential_version, c.password_hash
    FROM foundation.user_contacts uc
    JOIN foundation.users u ON u.id = uc.user_id
    JOIN foundation.user_credentials c ON c.user_id = u.id
    WHERE uc.kind = 'EMAIL' AND uc.identifier = p_email AND uc.verified_at IS NOT NULL;
$$;
REVOKE ALL ON FUNCTION foundation.get_user_password_hash(varchar) FROM PUBLIC;

DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='municipal_app') THEN
        GRANT SELECT, INSERT, UPDATE ON foundation.password_reset_tokens, foundation.mfa_totp_enrollments,
            foundation.mfa_recovery_codes, foundation.webauthn_credentials, foundation.webauthn_challenges,
            foundation.guest_sessions TO municipal_app;
        GRANT SELECT, INSERT, UPDATE ON foundation.external_identities,
            foundation.citizen_profiles, foundation.officer_profiles, foundation.admin_profiles,
            foundation.officer_assignments, foundation.user_role_assignments, foundation.account_invitations TO municipal_app;
        GRANT EXECUTE ON FUNCTION foundation.verify_service_secret(varchar, varchar),
            foundation.activate_user_account(uuid, varchar),
            foundation.verify_user_contact(uuid, varchar, timestamptz),
            foundation.upsert_user_credential(uuid, varchar),
            foundation.get_user_password_hash(varchar) TO municipal_app;
    END IF;
END;
$$;
