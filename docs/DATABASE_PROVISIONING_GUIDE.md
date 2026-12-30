# Database Provisioning Guide (Render PostgreSQL 17 + pgvector)

## 1. Migration vs Runtime Identity Separation
- **Migration User (`JANA_MIGRATION_USER`):** `municipal_migration` (provisioned by Render PostgreSQL Blueprint in [render.yaml](file:///C:/Projects/GURU/render.yaml)). Runs Flyway migrations `V1`–`V18` under schema `foundation`.
- **Runtime User (`JANA_DB_USER`):** `municipal_app` (least-privilege application user).

## 2. Extension Prerequisite (`pg_trgm` & `pgvector`)
Flyway `V18__hybrid_search_pgvector_rag.sql` uses `pg_trgm` and `vector` (`pgvector`, `vector(384)` with HNSW `vector_cosine_ops` index `idx_grievances_embedding_hnsw`). Because `REVOKE CREATE ON SCHEMA public FROM PUBLIC` is enforced, verify/create these extensions as the Render database owner/superuser **before** starting the application:
```sql
CREATE EXTENSION IF NOT EXISTS pg_trgm WITH SCHEMA public;
CREATE EXTENSION IF NOT EXISTS vector WITH SCHEMA public;
```
*(In local Docker/smoke testing, `infra/init.sh` pre-creates both extensions on `pgvector/pgvector:pg17`.)*

## 3. Manual Provisioning Steps on Render PostgreSQL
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
