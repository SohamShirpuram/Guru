# Business Backend Deployment Guide (`Module 20`)

- **Local Verification Image:** `docker build -t jana-business:verify backend` (non-root `10001:10001`, `eclipse-temurin:21-jre-alpine`, `-XX:MaxRAMPercentage=48`).
- **Mandatory Production Env Vars:** `JANA_DB_PASSWORD`, `JANA_MIGRATION_PASSWORD`, `JANA_REDIS_PASSWORD`, `JANA_PG_HOST`, `JANA_DATABASE`, `JANA_REDIS_HOST`, `JANA_PROD_KEYS`, `JANA_JWT_ISSUER`, `JANA_OTP_HMAC_SECRET`.
- **Production Readiness Status:** **NOT READY FOR PUBLIC DEPLOYMENT** until Auth Steps 6–10 (Login, OIDC, Password, MFA, GURU Machine Auth), cloud object storage, live Email/SMS/WhatsApp providers, and live FastAPI hosting are provisioned and verified.
- **3-Day Hackathon Runbook:** Apply Flyway `V1`–`V14` with `municipal_migration` after backup; keep `jana.features.ai-mode=DISABLED` if FastAPI is offline; enable `business-api-enabled` only after Auth Steps 6–10 pass.
