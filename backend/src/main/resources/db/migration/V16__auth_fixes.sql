SET LOCAL search_path = pg_catalog, foundation;

CREATE FUNCTION foundation.get_user_password_hash_by_id(p_user_id uuid)
RETURNS varchar LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, foundation AS $$
    SELECT c.password_hash
    FROM foundation.user_credentials c
    JOIN foundation.users u ON u.id = c.user_id
    WHERE c.user_id = p_user_id AND u.status = 'ACTIVE';
$$;
REVOKE ALL ON FUNCTION foundation.get_user_password_hash_by_id(uuid) FROM PUBLIC;

CREATE FUNCTION foundation.is_privileged_user(p_user_id uuid)
RETURNS boolean LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, foundation AS $$
    SELECT EXISTS (
        SELECT 1 FROM foundation.user_role_assignments g
        JOIN foundation.roles r ON r.id = g.role_id
        WHERE g.user_id = p_user_id
          AND r.code IN ('OFFICER','SECTION_HEAD','DEPARTMENT_HEAD','MUNICIPAL_ADMIN','SECURITY_ADMIN','SUPER_ADMIN')
    );
$$;
REVOKE ALL ON FUNCTION foundation.is_privileged_user(uuid) FROM PUBLIC;

CREATE FUNCTION foundation.is_admin_user(p_user_id uuid)
RETURNS boolean LANGUAGE sql SECURITY DEFINER SET search_path = pg_catalog, foundation AS $$
    SELECT EXISTS (
        SELECT 1 FROM foundation.user_role_assignments g
        JOIN foundation.roles r ON r.id = g.role_id
        WHERE g.user_id = p_user_id
          AND r.code IN ('MUNICIPAL_ADMIN','SECURITY_ADMIN','SUPER_ADMIN')
    );
$$;
REVOKE ALL ON FUNCTION foundation.is_admin_user(uuid) FROM PUBLIC;

DO $$
BEGIN
    IF EXISTS (SELECT FROM pg_roles WHERE rolname='municipal_app') THEN
        GRANT EXECUTE ON FUNCTION foundation.get_user_password_hash_by_id(uuid),
            foundation.is_privileged_user(uuid),
            foundation.is_admin_user(uuid) TO municipal_app;
    END IF;
END;
$$;
