# Step 4 · JWT and session management

**COMPLETE AND VERIFIED** for the internal human JWT and session management foundation.

[Specification](GURU-V3-STEP4-FULL.md) · [JWT, session, cookie and boundary contract](sessions.md)

`C:\Projects\GURU`, `vidhit79/jana-seva`, `feature/authentication-layer`. Preserved all verified Step 1–3 implementations and V1–V5 migrations. No branch switch, commit, push, merge, deployment, frontend, AI team, or Step 5 work. All 13 stage headings (A–M) are verified in [GURU-V3-STEP4-FULL.md](GURU-V3-STEP4-FULL.md).

## Checkpoints

| Stage | Status | Verification |
|---|---|---|
| A | PASS | Verified workspace, `feature/authentication-layer` branch, healthy `postgres:17-alpine` and `redis:7-alpine` Docker containers, `PONG` from Redis, and PostgreSQL `flyway_schema_history` at V1–V5 with preserved checksums (`-964167677`, `672465047`, `-1910653978`, `-1718106695`, `123711894`). |
| B | PASS | `V6__human_sessions.sql` adds `trusted_devices`, `user_sessions`, `token_families`, `refresh_tokens`, `login_history`, `signing_key_metadata`, and `security_events` with `guard_session()` trigger, SHA-256 digest uniqueness, `one_live_refresh` partial index, and narrow `municipal_app` grants. `SessionIT.schemaAndDevices` and `beforeRestart` verify V5->V6 upgrade, FK/status/digest constraints, concurrent creation, and zero plaintext token columns. |
| C | PASS | `HumanKeysTest.productionRequiresValidKeys`, `rotationAndRestart`, and `invalidSignaturesAndHeaders` verify RS256, >=2048-bit RSA enforcement, missing/invalid production key rejection, `*.spki` key rotation, emergency `retired_at` rejection in `SessionIT.rotationReuseAndRollback`, and unknown `kid` / `RS512` / `PlainJWT` rejection. |
| D | PASS | `HumanKeysTest.incorrectClaims` and `SessionIT.identityChecks` verify 900s access JWT lifetime, `iss`/`sub`/`aud`/`iat`/`exp`/`jti`/`sid` claims, `typ=at+jwt`, +5s clock skew, and rejection of tampered, expired, oversized (>4096), machine-audience, mismatched-owner, unknown-session, and stale `credential_version` tokens. |
| E | PASS | `SessionIT.rotationReuseAndRollback` and `concurrentDevicesRefreshAndLogout` verify 256-bit opaque refresh tokens, atomic rotation, cross-session rejection, `REUSE` detection revoking family and session, transaction rollback on retired key, and 10-thread concurrent refresh safety (1 successor, duplicate triggers `REUSE`). |
| F | PASS | `SessionIT.meaningfulActivityOnly` and `afterRestart` verify 15-minute inactivity expiration using injectable `Clock`, long-lived continuous sessions (5x800s), `rotate()` not extending `last_activity`, `remember_me` not bypassing inactivity, and `guard_session()` preventing backwards timestamps or reactivation. |
| G | PASS | `SessionIT.schemaAndDevices` verifies `current()`, `devices()` (sanitized `Browser`/`Mobile`/`Other` descriptions), `history()`, `remove(target)` (own vs cross-account denial), `logout(false)`, `logout(true)`, and independent session survival. HTTP endpoints remain deferred behind `Gateway` `.anyRequest().denyAll()`. |
| H | PASS | `SessionIT.livePermissions` and `httpBoundary` verify `HumanBearer` stateless `RequestAttributeSecurityContextRepository` integration, live `READ_SELF` grant/revocation, account suspension (`SUSPENDED`) denial, and Step 3 `Access` RBAC/ABAC preservation. |
| I | PASS | `HumanKeysTest.browserHeaders` and `SessionIT.httpBoundary` verify `__Secure-jana-refresh` (`Secure`, `HttpOnly`, `SameSite=Strict`, `Path=/api/v1/auth`, host-only, `Max-Age=2592000` for remember-me, `Max-Age=0` on logout), `Cache-Control: no-store`, CSRF 403 on `/api/v1/auth/refresh` and `/logout`, foreign `Origin` 403, and query-param token rejection. |
| J | PASS | `SessionIT.distributedCounterAndOutage` verifies Redis Lua rate limiter (`30/60s`), 20-thread concurrent increments, 1s TTL expiry, and actual `redis-cli shutdown nosave` outage failing closed without restoring revoked sessions. |
| K | PASS | `SessionIT` verifies `CREATED`, `NEW_DEVICE`, `REFRESH`, `REUSE`, `IDLE`, `REVOKED`, `KEY_ACTIVATED` security events; `CapturedOutput` confirms no raw access/refresh token logging; `git grep` confirms zero AI/HF/FastAPI references in `backend/src/main`; OSV (171 deps, 0 hits) and Gitleaks (0 leaks) pass. |
| L | PASS | `.\mvnw.cmd -B -ntp clean verify` exited 0 in 1m30s: 80/80 tests passed (16 Surefire unit + 64 Failsafe integration), 0 failures, 0 errors, 0 skipped. JaCoCo: 523/540 lines (96.85%), 348/434 branches (80.18%). Production JAR contains no test fixtures. |
| M | PASS | Verified `docs/GURU-V3-STEP4-FULL.md` (stages A–M), created `docs/sessions.md` and `docs/step-4-verification.md`, reviewed `git status`, confirmed no frontend/AI modifications, no commits/pushes/merges/deployments, and healthy Docker volumes. |

## Commands and test statistics

- `.\mvnw.cmd -B -ntp clean verify` (from `backend/`): **exit 0** (01:30 min).
  - **Surefire (16)**: `IdentifiersTest` 3, `HumanKeysTest` 5, `PipelinePolicyTest` 3, `CompatibilityTest` 2, `EnvironmentGuardTest` 2, `ErrorsTest` 1.
  - **Failsafe (64)**: `FoundationIT` 26, `IdentityIT` 13, `AuthorizationIT` 13, `SessionIT` 12.
  - **Total**: 80 discovered, 80 executed, 80 passed, 0 failed, 0 errors, 0 skipped.
  - **JaCoCo XML**: 523/540 lines (**96.85%**), 348/434 branches (**80.18%**), 147/150 methods, 67/68 classes.
- `jar tf backend/target/backend-1.0.0.jar`: confirmed only production classes under `BOOT-INF/classes/com/janaseva` (no test login fixtures).
- OSV dependency batch query (`backend/target/tree.txt`, 171 Maven coordinates): **0 vulnerabilities**.
- Gitleaks (`zricethezav/gitleaks:latest`, `--network none`): `git` (9 commits, 1.56 MB) **exit 0**, `dir` on `backend/src` (173.82 KB) **exit 0**.
- `git grep --no-index -ilE "huggingface|hf_token|fastapi|inference" -- backend/src/main`: **exit 1** (0 matches).

## Change inventory

- **Added**: `docs/sessions.md`, `docs/step-4-verification.md`, `docs/GURU-V3-STEP4-FULL.md`, `backend/src/main/resources/db/migration/V6__human_sessions.sql`, `backend/src/main/java/com/janaseva/auth/rbac/{BrowserTokens,HumanBearer,HumanKeys,HumanSessions,RefreshLimit,SessionSecurity}.java`, `backend/src/test/java/com/janaseva/auth/rbac/{HumanKeysTest,SessionIT}.java`.
- **Modified**: `backend/src/main/java/com/janaseva/auth/security/Gateway.java` (wired `SessionSecurity` filter and `RequestAttributeSecurityContextRepository`), `README.md` (existing uncommitted change).
