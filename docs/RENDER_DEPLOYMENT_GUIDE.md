# Render Deployment Guide

## 1. Blueprint Overview (`render.yaml`)
- **Service:** `jana-seva-backend` (`env: docker`, `region: singapore`, `plan: free`, `autoDeployTrigger: "off"`, `rootDir: backend`, `dockerfilePath: ./Dockerfile`, `healthCheckPath: /actuator/health`).
- **Database:** `jana-seva-db` (`plan: free`, `region: singapore`, `databaseName: janaseva`, `user: municipal_migration`).

## 2. Pre-Deployment Manual Steps
1. Apply the Blueprint in Render (do **not** auto-deploy yet).
2. Connect to `jana-seva-db` as database owner/superuser and ensure `pg_trgm` and `vector` (`pgvector`) extensions are enabled in `public` (`CREATE EXTENSION IF NOT EXISTS pg_trgm WITH SCHEMA public; CREATE EXTENSION IF NOT EXISTS vector WITH SCHEMA public;`).
3. Provision the least-privilege `municipal_app` role (see [DATABASE_PROVISIONING_GUIDE.md](file:///C:/Projects/GURU/docs/DATABASE_PROVISIONING_GUIDE.md)).
4. Populate all `sync: false` secrets in the Render dashboard (`JANA_DB_PASSWORD`, `SPRING_DATA_REDIS_PASSWORD`, `JANA_PROD_KEYS`, `JANA_JWT_ISSUER`, `JANA_OTP_HMAC_SECRET`, `JANA_MFA_ENCRYPTION_KEY`, `JANA_AUDIT_HMAC_SECRET`, `JANA_ORIGINS`, `SUPABASE_SECRET_KEY`, `GMAIL_*`). Keep `GURU_AI_ENABLED=false`, `SEARCH_VECTOR_ENABLED=false`, `CLAMAV_ENABLED=false`, and `AUTH_SMS_OTP_ENABLED=false` until external providers are ready.
5. Trigger a manual deploy and verify `/actuator/health` returns `200 OK` (`{"status":"UP"}`).
6. Once live URLs are assigned, register the Google OAuth callback URL (`<APP_BACKEND_URL>/api/v1/auth/oauth/google/callback`) and set `AUTH_GOOGLE_ENABLED=true` if desired.
