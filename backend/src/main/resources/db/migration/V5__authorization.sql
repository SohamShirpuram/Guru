-- Vocabulary only. A deployment administrator must approve each role mapping.
INSERT INTO foundation.permissions(code) VALUES
    ('identity:manage_officer'), ('identity:review_security'), ('identity:review_global'),
    ('identity:work_assigned')
ON CONFLICT (code) DO NOTHING;

-- Never grant service credentials or write privileges to the policy reader.
DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='municipal_app') THEN
        GRANT SELECT (id, status, audience, credential_version)
            ON foundation.service_accounts TO municipal_app;
        GRANT SELECT (service_id, audience, permission)
            ON foundation.service_permissions TO municipal_app;
    END IF;
END;
$$;
