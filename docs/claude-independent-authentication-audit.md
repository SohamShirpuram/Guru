# Jana Seva 3.0 (GURU V3) — Independent Authentication Layer Audit

**Audit Date:** 2026-12-30  
**Workspace:** `C:\Projects\GURU`  
**Repository / Branch:** `https://github.com/vidhit79/jana-seva.git` (`feature/authentication-layer`, HEAD `8b03f19`)  
**Overall Verdict:** **VERIFIED WITH NON-BLOCKING FINDINGS** *(Covers Milestones 1–5; Milestones 6–16 are NOT IMPLEMENTED)*

---

## 1. Executive Summary

An independent, non-destructive code, configuration, migration, security, and test audit was executed across `C:\Projects\GURU` for the Jana Seva 3.0 (GURU V3) authentication and authorization layer.

- **Scope Verified:** Milestones 1 through 5 (Foundation, Central Identity & Schema, Core RBAC/ABAC, JWT & Session Management, and Multichannel OTP Infrastructure) are implemented and backed by PostgreSQL 17, Redis 7, Flyway migrations `V1`–`V7`, and isolated Testcontainers integration tests.
- **Test & Coverage Evidence:** `.\mvnw.cmd -B -ntp clean verify` exited **0** in `01:44 min`: **88/88 tests passed** (20 Surefire unit tests, 68 Failsafe integration tests, 0 failures, 0 errors, 0 skipped). JaCoCo measured **978/1,072 lines (91.23%)** and **502/687 branches (73.07%)** across 91 classes.
- **Security & Secret Scans:** OSV batch query over **175 Maven coordinates** returned **0 known vulnerabilities**. Containerized Gitleaks (`zricethezav/gitleaks:latest`, `--network none`) scanned 9 git commits (1.56 MB) and `backend/src` (255.80 KB) with **0 leaks**. `git grep` over `backend/src/main` confirmed **0** Hugging Face, FastAPI, or inference runtime dependencies.
- **Findings:** **0 Critical**, **0 High**, **1 Medium** (`HumanSessions.touch()` only wired on `remove()`, not general authenticated activity), **3 Low** (`Gateway` CORS headers/methods for future endpoints, `OtpService` exception detail string, `backend/scan.ps1` PowerShell 5.1 incompatibility), and **2 Informational** items (Steps 6–16 not implemented; uncommitted working tree).

---

## 2. Environment & Stack Verification (Stages A–B)

| Component | Observed Evidence |
|---|---|
| Workspace & Git | `C:\Projects\GURU`, branch `feature/authentication-layer`, remote `origin` = `https://github.com/vidhit79/jana-seva.git`, HEAD `8b03f19 Initial commit`. Uncommitted work preserved (`M README.md`, untracked `backend/`, `docs/`, `infra/`, `compose.yaml`, `.env.example`, `.gitignore`, `.gitattributes`, `.vscode/`, `local.ps1`). `G:\Projects\yup` was never accessed. |
| Java & Maven | OpenJDK `21.0.12.1` (Microsoft LTS), Apache Maven `3.9.16` via `backend/mvnw.cmd`. |
| Spring Boot Stack | Spring Boot `4.2.1` (`pom.xml`), Spring Security, Spring Data JPA, Hibernate, Flyway, Spring Data Redis, Jakarta Validation, Jackson, Actuator, Mail, Testcontainers, JaCoCo `0.8.14`. |
| Docker & WSL2 | Docker `29.10.2`, Docker Compose `v5.8.1`, WSL2 `docker-desktop` running, 16 CPUs, `7.42 GiB` (`7966949376` bytes) Docker memory, `15.32 GB` host RAM (`3.12 GB` free), `~230.5 GiB` free on `C:`. |
| Local Containers | `jana-foundation-postgres-1` (`postgres:17-alpine`, healthy, `127.0.0.1:15432->5432`), `jana-foundation-redis-1` (`redis:7-alpine`, healthy, `127.0.0.1:6379->6379`), volumes `jana-foundation_pg` and `jana-foundation_cache` intact. |

---

## 3. Audit Checkpoints (Stages A–M)

| Stage | Scope | Status | Summary Evidence |
|---|---|---|---|
| **A** | Workspace & Git | **PASS** | Verified `C:\Projects\GURU`, `feature/authentication-layer`, `origin`, uncommitted files preserved. |
| **B** | Environment | **PASS** | Java 21.0.12.1, Maven 3.9.16, Docker 29.10.2, Compose v5.8.1, WSL2, healthy Postgres 17 & Redis 7. |
| **C** | Step 1 Foundation | **PASS** | `pom.xml`, `application*.yml`, `EnvironmentGuard`, `Gateway`, `RequestTrace`, `Errors`, `Dockerfile` (non-root `10001:10001`), `V1__secure_foundation.sql`, `FoundationIT` (26/26). |
| **D** | Step 2 Identity & DB | **PASS** | `V2__identity.sql`, `V3__reference.sql`, `V4__pending_only.sql`; `guard_identity()` trigger, `ON DELETE RESTRICT`, `verified_identifier`, RLS on `users`/`account_status_history`, `IdentityIT` (13/13), `IdentifiersTest` (3/3). |
| **E** | Step 3 Authorization | **PASS** | `V5__authorization.sql`, `Access`, `PolicyStore`, `PipelinePolicy`, `Actor`, `MachineScopes`; live SQL joins, MFA required for privileged roles, self-management blocked, `AuthorizationIT` (13/13), `PipelinePolicyTest` (3/3). |
| **F** | Step 4 JWT & Sessions | **PASS** | `V6__human_sessions.sql`, `HumanKeys` (RS256, `>=2048`-bit, `at+jwt`, 900s), `HumanSessions` (256-bit opaque SHA-256 refresh, `REUSE` revocation, `pg_advisory_xact_lock`, 15-min idle), `BrowserTokens`, `RefreshLimit`, `SessionIT` (12/12), `HumanKeysTest` (5/5). |
| **G** | Step 5 Multichannel OTP | **PASS** | `V7__otp_audit.sql`, `OtpCrypto` (`SecureRandom` `%06d`, `HmacSHA256`), `RedisOtpStore` (atomic Lua), `OtpRateLimiter` (fail-closed), `EmailOtpAdapter`, `SmsOtpAdapter`, `WhatsAppOtpAdapter`, `MockOtpDeliveryAdapter` (non-prod guard), `OtpUnitTest` (4/4), `OtpIT` (4/4). |
| **H** | Steps 6–16 Roadmap | **NOT IMPLEMENTED** | Steps 6–16 have no HTTP endpoints, password hashing/reset, TOTP/WebAuthn, OIDC, or GURU OAuth2 token issuance yet; intentionally deferred. |
| **I** | Security & Secrets | **PASS** | OSV (175 deps, 0 vulns), Gitleaks (`git` + `src`, 0 leaks), `.gitignore` excludes `.env`, `*.pem`, `*.key`, `*.pk8`. (`scan.ps1` has PS 5.1 syntax issue; manual OSV run succeeded.) |
| **J** | AI Isolation | **PASS** | `0` HF/FastAPI/inference matches in `backend/src/main`; `docs/guru.md` boundaries documented; `PipelinePolicy` blocks AI official decisions; `service_accounts.secret_digest` hidden from `municipal_app`. |
| **K** | Regression Suite | **PASS** | `.\mvnw.cmd -B -ntp clean verify` exit 0: 88/88 passed (20 Surefire + 68 Failsafe), Testcontainers Postgres 17 & Redis 7, JaCoCo 91.23% lines / 73.07% branches. |
| **L** | Production Readiness | **PASS (for Steps 1–5)** | `application-prod.yml` + `EnvironmentGuard` + `HumanKeys` + `OtpCrypto` enforce TLS, `JANA_PROD_KEYS`, `JANA_JWT_ISSUER`, `JANA_OTP_HMAC_SECRET`, and disable mocks. External providers/hosting remain unprovisioned. |
| **M** | Audit Deliverables | **PASS** | Created `docs/claude-*.md` reports; preserved all existing Antigravity docs, code, and volumes; no commits/pushes. |

---

## 4. Milestone Status Summary

| # | Milestone | Historical Status | Independent Status | Evidence & Notes | Blockers | Recommendation |
|---|---|---|---|---|---|---|
| 1 | Secure foundation | Approved | **PASS** | `Gateway`, `EnvironmentGuard`, `Errors`, `RequestTrace`, `Dockerfile`, `V1`, `FoundationIT` (26/26) | None | **Approve** |
| 2 | Central identity & schema | Approved | **PASS** | `V2`–`V4`, `guard_identity()`, RLS, `IdentifiersTest` (3/3), `IdentityIT` (13/13) | None | **Approve** |
| 3 | Core authorization / RBAC | Reported complete | **PASS** | `V5`, `Access`, `PolicyStore`, `PipelinePolicy`, `AuthorizationIT` (13/13), `PipelinePolicyTest` (3/3) | None | **Approve** |
| 4 | JWT & session management | Reported complete | **PASS** | `V6`, `HumanKeys`, `HumanSessions`, `BrowserTokens`, `RefreshLimit`, `HumanKeysTest` (5/5), `SessionIT` (12/12) | None *(1 Medium for Step 6+)* | **Approve** |
| 5 | Multichannel OTP infra | Reported complete | **PASS** | `V7`, `OtpCrypto`, `RedisOtpStore`, `OtpRateLimiter`, adapters, `OtpUnitTest` (4/4), `OtpIT` (4/4) | None *(1 Low for Step 6+)* | **Approve** |
| 6 | Citizen & guest auth | Pending | **NOT IMPLEMENTED** | No HTTP auth controllers, OIDC, or guest endpoints | Out of scope | Begin next |
| 7–16 | Dept auth, Password, MFA, GURU, Pipelines, API, Audit, Pentest, Deploy | Pending | **NOT IMPLEMENTED** | Deferred; schema/policy foundations exist in `V2`–`V7` | Out of scope | Follow roadmap |

---

## 5. Commands Executed & Observed Results

| Command | Directory | Exit Code | Key Output |
|---|---|---|---|
| `git rev-parse --show-toplevel; git branch --show-current; git remote -v; git status --short; git log -5 --oneline` | `C:\Projects\GURU` | `0` | `C:/Projects/GURU`, `feature/authentication-layer`, `vidhit79/jana-seva.git`, `8b03f19 Initial commit` |
| `java -version; docker --version; docker compose version; wsl -l -v` | `C:\Projects\!guru` | `0` | Java `21.0.12.1`, Docker `29.10.2`, Compose `v5.8.1`, WSL2 `docker-desktop` Running |
| `.\mvnw.cmd -version` | `C:\Projects\GURU\backend` | `0` | Apache Maven `3.9.16`, Java `21.0.12.1` |
| `git grep --no-index -ilE "huggingface\|hf_token\|fastapi\|inference" -- backend/src/main` | `C:\Projects\GURU` | `1` | 0 matches in production source |
| `powershell -File backend/scan.ps1` | `C:\Projects\GURU` | `1` | Generated `target/tree.txt`; failed on `-MaximumRetryCount` (requires PS 7+) |
| Inline PS 5.1 OSV `querybatch` against `target/tree.txt` | `C:\Projects\GURU\backend` | `0` | `OSV checked 175 Maven dependencies, hits=0` |
| `docker run --rm --network none -v "C:\Projects\GURU:/src:ro" zricethezav/gitleaks:latest git --redact --no-banner --log-opts=--all /src` | `C:\Projects\GURU` | `0` | 9 commits scanned (1.56 MB), no leaks found |
| `docker run --rm --network none -v "C:\Projects\GURU\backend\src:/src:ro" zricethezav/gitleaks:latest dir --redact --no-banner /src` | `C:\Projects\GURU` | `0` | `255.80 KB` scanned, no leaks found |
| `.\mvnw.cmd -B -ntp clean verify` | `C:\Projects\GURU\backend` | `0` | `01:44 min`; Surefire `20/20`, Failsafe `68/68`, JaCoCo `978/1072` lines (`91.23%`), `502/687` branches (`73.07%`) |
