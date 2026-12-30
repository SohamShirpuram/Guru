# Database Provisioning Guide (Render PostgreSQL 17)

## 1. Migration vs Runtime Identity Separation
- **Migration User (`JANA_MIGRATION_USER`):** `municipal_migration` (provisioned by Render PostgreSQL Blueprint in [render.yaml](file:///C:/Projects/GURU/render.yaml)). Runs Flyway migrations `V1`–`V17` under schema `foundation`.
- **Runtime User (`JANA_DB_USER`):** `municipal_app` (least-privilege application user).

## 2. Manual Provisioning Steps on Render PostgreSQL
Connect to `jana-seva-db` as `municipal_migration` and execute:
```sql
CREATE ROLE municipal_app WITH LOGIN PASSWORD '<STRONG_GENERATED_PASSWORD>';
GRANT USAGE ON SCHEMA foundation TO municipal_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA foundation TO municipal_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA foundation TO municipal_app;
-- Enforce append-only audit security (V17)
REVOKE UPDATE, DELETE, TRUNCATE ON foundation.security_detections, foundation.audit_chain FROM municipal_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA foundation GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO municipal_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA foundation GRANT USAGE, SELECT ON SEQUENCES TO municipal_app;
```
Then set `JANA_DB_PASSWORD` in the Render dashboard (`sync: false`).
