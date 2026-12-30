# Jana Seva 3.0 (GURU V3) — Authentication Requirements Matrix

**Audit Date:** 2026-12-30  
**Scope:** Master specification Sections 3–17 mapped against `C:\Projects\GURU`

---

## 1. Implemented Milestones (Steps 1–5)

| Requirement Area | Spec Section | Status | Implementation Evidence | Test Evidence |
|---|---|---|---|---|
| Java 21, Spring Boot 4.x, Maven Wrapper | §3, Step 1 | **PASS** | `backend/pom.xml` (Boot `4.2.1`, Java `21`), `backend/mvnw.cmd` (`3.9.16`) | `CompatibilityTest` (2/2) |
| PostgreSQL 17, Redis 7, Flyway, Validate | §3, §15, Step 1 | **PASS** | `compose.yaml`, `application.yml` (`ddl-auto: validate`, `clean-disabled: true`), `V1`–`V7` | `FoundationIT` (26/26) |
| Non-root minimal Docker image | §15, Step 1 | **PASS** | `backend/Dockerfile` (`eclipse-temurin:21-jre-alpine`, `USER 10001:10001`, `MaxRAMPercentage=48`) | Verified via `Dockerfile` inspection |
| Prod TLS & mandatory secret fail-closed | §7, §8, §15 | **PASS** | `EnvironmentGuard.java`, `application-prod.yml`, `HumanKeys.java`, `OtpCrypto.java` | `EnvironmentGuardTest` (2/2), `HumanKeysTest`, `OtpUnitTest` |
| Central identity & org hierarchy schema | §5, §6, §15, Step 2 | **PASS** | `V2__identity.sql`, `V3__reference.sql`, `V4__pending_only.sql` (`users`, `user_contacts`, `external_identities`, `municipalities`, `departments`, `sub_departments`, `wards`, `officer_assignments`, `roles`, `permissions`, `service_accounts`) | `IdentityIT` (13/13), `IdentifiersTest` (3/3) |
| Least-privilege DB role & RLS | §13, §15, Step 2 | **PASS** | `infra/init.sh`, `V4__pending_only.sql`, `V5__authorization.sql` (`municipal_app` cannot read `service_accounts.secret_digest` or mutate verified contacts/active users) | `IdentityIT.applicationPrivileges`, `AuthorizationIT.machineBoundaries` |
| Default-deny RBAC/ABAC & scope isolation | §6, Step 3 | **PASS** | `Gateway.java` (`.anyRequest().denyAll()`), `Access.java`, `PolicyStore.java` (live SQL snapshot, MFA required for privileged roles, self-manage blocked) | `AuthorizationIT` (13/13) |
| Pipeline A/B & AI decision boundaries | §4, §6, Step 3 | **PASS** | `PipelinePolicy.java` (`APPROVE`/`REJECT`/`artifactAllowed` return `false`; `SENSITIVE` requires MFA), `docs/guru.md` | `PipelinePolicyTest` (3/3) |
| RS256 JWT (15m), key rotation, claim checks | §7, Step 4 | **PASS** | `HumanKeys.java` (`RS256` allowlist, `>=2048`-bit, `at+jwt`, `900s` exp, `*.spki` rotation, `JANA_PROD_KEYS`/`JANA_JWT_ISSUER`) | `HumanKeysTest` (5/5), `SessionIT` |
| Opaque refresh rotation, reuse detection, idle | §7, Step 4 | **PASS** | `V6__human_sessions.sql` (`guard_session()`, `one_live_refresh`), `HumanSessions.java` (`pg_advisory_xact_lock`, `REUSE` family revocation, `900s` idle, unlimited count/duration) | `SessionIT` (12/12) |
| HttpOnly Secure SameSite=Strict refresh cookie | §7, Step 4 | **PASS** | `BrowserTokens.java` (`__Secure-jana-refresh`, `Path=/api/v1/auth`, `Cache-Control: no-store`) | `HumanKeysTest.browserHeaders`, `SessionIT.httpBoundary` |
| Redis distributed refresh rate limit & fail-closed | §7, §15, Step 4 | **PASS** | `RefreshLimit.java` (Lua `30/60s`, returns `false` on Redis exception) | `SessionIT.distributedCounterAndOutage` |
| Multichannel OTP (6-digit, 5m, 5 attempts, HMAC) | §8, Step 5 | **PASS** | `OtpPolicy.java`, `OtpCrypto.java` (`SecureRandom`, `HmacSHA256`), `RedisOtpStore.java` (atomic Lua, `REPLACED`, single-use `OtpVerificationResult`) | `OtpUnitTest` (4/4), `OtpIT` (4/4) |
| OTP rate limits, adapters, audit, non-prod mock | §8, Step 5 | **PASS** | `OtpRateLimiter.java`, `EmailOtpAdapter`, `SmsOtpAdapter`, `WhatsAppOtpAdapter`, `MockOtpDeliveryAdapter`, `V7__otp_audit.sql` | `OtpUnitTest`, `OtpIT` |

---

## 2. Remaining Roadmap (Steps 6–16 Gap Analysis)

| Step | Milestone | Current State | Missing Implementation |
|---|---|---|---|
| **6** | Citizen & guest auth | **NOT IMPLEMENTED** | REST endpoints under `/api/v1/auth/**`, registration, password/OTP login, Google OIDC (`nonce`/`state`/verified linking), guest session issuance, `HumanSessions.touch()` on authenticated requests, CORS `Authorization` header. |
| **7** | Department & admin auth | **NOT IMPLEMENTED** | Officer/admin activation endpoints using `account_invitations`, scoped officer creation by `SECTION_HEAD`/`DEPARTMENT_HEAD`, optional privileged IP allowlisting. |
| **8** | Password management | **NOT IMPLEMENTED** | Argon2id encoder/verifier (min 12/15 chars), k-anonymity/breach check, 15-min single-use reset tokens, automatic session revocation on password change/reset, lockout integration. |
| **9** | MFA (TOTP, WebAuthn, recovery) | **NOT IMPLEMENTED** | TOTP enrollment/verification (encrypted secrets, replay protection), WebAuthn/passkeys, 10 hashed single-use recovery codes, step-up MFA, admin-assisted recovery. |
| **10** | GURU V3 machine auth | **NOT IMPLEMENTED** | OAuth 2.0 Client Credentials token endpoint for `ROLE_GURU_SERVICE` (5-min JWTs, `GURU_API`/`JANA_CALLBACK` audiences, secret rotation, emergency revocation). |
| **11** | Pipeline-specific auth contracts | **NOT IMPLEMENTED** | Endpoint-level `@PreAuthorize` adapters wiring `PipelinePolicy` to `/grievances/**`, `/applications/**`, `/officer/**`. |
| **12** | Document & AI data security contracts | **NOT IMPLEMENTED** | Short-lived single-use document retrieval references, AI request/response schema & evidence validation adapters. |
| **13** | API & advanced security | **NOT IMPLEMENTED** | Login failure 5->15m lockout, CAPTCHA trigger, credential stuffing / risk scoring, webhook signature verification, request size limits. |
| **14** | Audit logging & monitoring | **PARTIAL** | `security_events` (`V6`) and `otp_audit_events` (`V7`) exist; missing unified durable audit sink for `Access` `Decision` events, Prometheus/Grafana dashboards, and keyed tamper-evidence chaining. |
| **15** | Complete auth testing & review | **NOT IMPLEMENTED** | Full end-to-end auth flow tests across Steps 6–14 and external security review. |
| **16** | Cloud integration & deployment | **NOT IMPLEMENTED** | Live SMTP/SMS/WhatsApp/Google OIDC credentials, production `JANA_PROD_KEYS` / `JANA_OTP_HMAC_SECRET`, Render/Netlify/Upstash deployment & rollback runbook. |
