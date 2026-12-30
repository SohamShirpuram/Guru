# Security Test Report

## 1. Automated Test Execution (`.\mvnw.cmd -B -ntp clean verify`)
- **Surefire (Unit Tests):** `24` run, `0` failures, `0` errors, `0` skipped.
- **Failsafe (Integration Tests, PostgreSQL 17 + Redis 7 Testcontainers):** `86` run, `0` failures, `0` errors, `0` skipped.
- **Total:** **110 / 110 passing** (`BUILD SUCCESS` in `02:20 min`).
- **JaCoCo:** `183` classes analyzed (`backend/target/jacoco.exec`).
- **`DefenceInDepthSecurityIT` (5/5 passing):**
  - `ssrfValidatorBlocksPrivateAndNonHttpsTargets`: verified HTTPS-only, userinfo, loopback, link-local (`169.254.169.254`), RFC1918 (`10.0.0.5`, `192.168.1.1`), and host allowlist enforcement.
  - `turnstileValidatesActionReplayAndProdDummyRejection`: verified mocked Cloudflare Turnstile verification, action/hostname matching, Redis replay rejection (`403 CAPTCHA_REPLAYED`), and production dummy-token rejection.
  - `distributedRateLimiterEnforcesLimitsAndFailClosedOutage`: verified `429 RATE_LIMIT_EXCEEDED` and fail-closed (`503`) vs fail-open behavior on Redis outage.
  - `securityMonitorAuditChainDetectsTampering`: verified `V17` `security_detections` + `HmacSHA256` `audit_chain` integrity and tamper detection.
  - `gatewayEnforcesHeadersInputValidationAndDefaultDeny`: verified `CSP`, `Referrer-Policy`, `Permissions-Policy`, `400` on malformed JSON (no `trace`), `415` on unsupported `text/plain`, safe `4xx` on SQLi/XSS payloads, and `401` on unauthenticated `/api/v1/grievances`.

## 2. Static & Supply-Chain Scans
- **OSV Dependency Scan (`backend/scan.ps1`):** `176` Maven dependencies checked, **0 vulnerabilities** (`bcprov-jdk18on:1.85`).
- **Gitleaks (`zricethezav/gitleaks:latest` on `backend/src`):** `600.16 KB` scanned in `435ms`, **no leaks found**.
- **Unavailable Local CLIs:** `pwsh`, `trivy`, `semgrep`, and `osv-scanner` CLIs are not installed on local `PATH` (Trivy runs via `.github/workflows/security.yml`).

## 3. Production Container Smoke Test (`jana-final:verify`, 512 MiB limit)
- **Status:** `UP`, non-root `uid=10001 gid=10001 groups=10001`
- **Memory:** `323.6MiB / 512MiB`, peak `344444928` bytes (~328.5 MiB)
- **Shutdown:** Exit `143` (graceful SIGTERM), `OOMKilled=false`
