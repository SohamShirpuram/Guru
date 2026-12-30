# Jana Seva 3.0 (GURU V3) — Independent Security Findings

**Audit Date:** 2026-12-30  
**Scope:** Static and runtime audit of `C:\Projects\GURU` (Milestones 1–5)

---

## Summary by Severity

- **Critical:** 0
- **High:** 0
- **Medium:** 1
- **Low:** 3
- **Informational:** 2

---

## Findings

### [MED-01] `HumanSessions.touch()` is only invoked on device removal, not general authenticated activity
- **Severity:** Medium
- **Milestone:** Step 4 (Impacts Step 6+ integration)
- **Requirement:** §7 — 15-minute inactivity timeout (meaningful user activity extends idle window; background refresh does not).
- **Location:** `backend/src/main/java/com/janaseva/auth/rbac/HumanSessions.java` (lines 254–264)
- **Observed Evidence:** `touch(State s)` updates `foundation.user_sessions.last_activity = greatest(last_activity, ?)`. It is only called inside `remove(UUID target)` when `!target.equals(s.id)`. Neither `authenticate(String token)`, `current()`, `devices()`, nor `history()` updates `last_activity`.
- **Impact:** Currently non-blocking because no human HTTP endpoints are exposed behind `Gateway`. Once Step 6+ endpoints are added, active users making authenticated API calls will still be expired after 15 minutes from login unless endpoints call `touch`.
- **Remediation:** Expose an explicit `touch` hook for meaningful user-initiated authenticated endpoints (excluding `/api/v1/auth/refresh`) in Step 6.
- **Regression Test:** Add an integration test verifying an authenticated non-refresh endpoint advances `last_activity` while `rotate()` does not.
- **Approval Blocker:** No (for Steps 1–5); Yes before Step 6 completion.

---

### [LOW-01] `Gateway` CORS configuration omits `Authorization` header and `PUT`/`PATCH`/`DELETE` methods
- **Severity:** Low
- **Milestone:** Step 1 (Impacts Step 6+ SPA integration)
- **Requirement:** §12 — CORS configuration for React/Vite frontend.
- **Location:** `backend/src/main/java/com/janaseva/auth/security/Gateway.java` (lines 31–32)
- **Observed Evidence:** `cors.setAllowedHeaders(List.of("Content-Type", "X-CSRF-TOKEN", "X-Correlation-ID"))` and `cors.setAllowedMethods(List.of("GET", "POST"))`.
- **Impact:** Safe while all routes except `/actuator/health` are denied. Future Bearer-authenticated SPA calls and `DELETE`/`PATCH` endpoints will fail CORS preflight unless updated.
- **Remediation:** Add `"Authorization"` to `allowedHeaders` and required HTTP methods when Step 6+ routes are introduced.
- **Approval Blocker:** No.

---

### [LOW-02] `OtpService.verifyOtp` embeds Redis outcome state in `OtpException` message
- **Severity:** Low
- **Milestone:** Step 5 (Impacts Step 6+ HTTP controllers)
- **Requirement:** §5, §8 — Enumeration-resistant error responses.
- **Location:** `backend/src/main/java/com/janaseva/auth/otp/OtpService.java` (line 121)
- **Observed Evidence:** `throw new OtpDomain.OtpException("OTP_VERIFICATION_FAILED", "OTP verification failed: " + outcome);` where `outcome` can be `MISSING`, `EXPIRED`, `LOCKED`, `MISMATCH`, `NOT_PENDING:*`, or `SCOPE_MISMATCH`.
- **Impact:** Currently mitigated because `Errors.java` returns `{"status": 500}` without message details and no OTP HTTP controller exists. Future controllers must never serialize `ex.getMessage()` to clients.
- **Remediation:** Return a generic sanitized error code/message at the HTTP controller boundary in Step 6+.
- **Approval Blocker:** No.

---

### [LOW-03] `backend/scan.ps1` fails on Windows PowerShell 5.1
- **Severity:** Low
- **Milestone:** Step 1 (DevSecOps tooling)
- **Requirement:** §19 Stage I — Automated dependency vulnerability scanning.
- **Location:** `backend/scan.ps1` (line 13)
- **Observed Evidence:** Running `powershell -File backend/scan.ps1` failed with `A parameter cannot be found that matches parameter name 'MaximumRetryCount'` because `-MaximumRetryCount` on `Invoke-RestMethod` requires PowerShell 7+ (`pwsh`), which is not installed on `PATH`.
- **Impact:** OSV scan could not execute via `powershell.exe` without removing `-MaximumRetryCount`; direct PowerShell 5.1 OSV query confirmed 0 vulnerabilities across 175 dependencies.
- **Remediation:** Replace `-MaximumRetryCount 2` with a PowerShell 5.1-compatible retry loop.
- **Approval Blocker:** No.

---

### [INFO-01] Milestones 6–16 are not yet implemented
- **Severity:** Informational
- **Milestone:** Steps 6–16
- **Observed Evidence:** Only internal foundation, schema, RBAC/ABAC, JWT/session, and OTP infrastructure exist. No login, registration, password hashing, MFA, or GURU OAuth2 endpoints exist.

---

### [INFO-02] Working tree contains uncommitted changes for Steps 1–5
- **Severity:** Informational
- **Milestone:** Steps 1–5
- **Observed Evidence:** `git status --short` shows `M README.md` and untracked `backend/`, `docs/`, `infra/`, `compose.yaml`, `.env.example`, `.gitignore`, `.gitattributes`, `.vscode/`, `local.ps1`.
