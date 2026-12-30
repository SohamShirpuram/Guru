INSERT INTO foundation.roles(code, scope) VALUES
    ('CITIZEN', 'SELF'),
    ('OFFICER', 'SECTION'),
    ('SECTION_HEAD', 'SECTION'),
    ('DEPARTMENT_HEAD', 'DEPARTMENT'),
    ('MUNICIPAL_ADMIN', 'MUNICIPAL'),
    ('SECURITY_ADMIN', 'MUNICIPAL'),
    ('SUPER_ADMIN', 'GLOBAL')
ON CONFLICT (code) DO NOTHING;

-- Inert permission vocabulary only. No default grants or accounts.
INSERT INTO foundation.permissions(code) VALUES ('identity:read_self'), ('identity:read_scope')
ON CONFLICT (code) DO NOTHING;
