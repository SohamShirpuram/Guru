# Hackathon Demo Guide (Jana Seva 3.0)

## 1. Local Demo Startup
1. Start local PostgreSQL 17 and Redis 7 (`docker compose up -d`).
2. Load local dev environment variables via `. .\local.ps1` (synthetic dev-only credentials).
3. Start the backend (`cd backend; .\mvnw.cmd spring-boot:run`) or run `infra/image-smoke.ps1 -ImageName jana-final:verify -Mode prod` for isolated production-profile verification.

## 2. Demonstration Flows (Synthetic Data Only)
- **Multilingual Intake (English / Hindi / Marathi):** Submit complaint drafts via `/api/v1/grievances` with synthetic citizen/guest sessions.
- **Guest vs Major Auth:** Minor complaints eligible for guest intake; major complaints require authenticated citizen identity.
- **Officer & Sequential Queue Processing:** Demonstrate department/ward isolation, area-wise sequential queue advancement, and `HmacSHA256` audit chain verification (`SecurityMonitorService.verifyChainIntegrity()`).
- **Manual Fallback:** With `GURU_AI_ENABLED=false`, all grievance intake, severity rules, and routing operate deterministically without external AI credentials.
