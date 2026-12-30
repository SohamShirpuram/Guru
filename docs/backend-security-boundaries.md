# Jana Seva 3.0 — Business Backend Security Boundaries

1. **Auth Baseline:** `Gateway.java` enforces default-deny in production; `HumanBearer` validates RS256 JWTs + live PostgreSQL session state; `Access` + `PolicyStore` enforce RBAC/ABAC and MFA for privileged roles.
2. **Business API Gating:** `jana.features.business-api-enabled=false` by default; business controllers are not exposed in production until Auth Steps 6–10 are complete.
3. **AI Boundary:** `GURU` cannot submit unconfirmed complaints, approve/reject applications, resolve/delete complaints, or alter queue ordering. No secrets, passwords, OTPs, or tokens are ever sent to AI.
4. **Data Privacy:** No PII/secrets in logs (`logback-spring.xml` allowlist). Private documents use UUIDs, safe generated storage keys, and owner/officer authorization checks.
