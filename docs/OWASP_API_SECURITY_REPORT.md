# OWASP API Security Report

## 1. Automated MockMvc & Integration Verification
Verified via [DefenceInDepthSecurityIT.java](file:///C:/Projects/GURU/backend/src/test/java/com/janaseva/auth/security/DefenceInDepthSecurityIT.java) (`5/5` passing) and full Failsafe suite (`86/86` passing):
- Default-deny `.anyRequest().denyAll()` and `401` on unauthenticated `/api/v1/grievances`.
- Security headers on `/actuator/health`: `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'`, `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy: geolocation=(), microphone=(), camera=()`.
- Malformed JSON (`400`, no `trace`), unsupported `text/plain` (`415`), SQLi/XSS payloads (`4xx`), SSRF private/loopback/metadata blocking (`OutboundUrlValidator`), Redis rate-limiter fail-closed (`503`) and `429`, Turnstile replay/dummy rejection, and `HmacSHA256` `audit_chain` tamper detection.

## 2. OWASP ZAP Local API Scan
- **Status:** `BLOCKED` locally while `com.docker.service` is stopped during host `Docker Desktop Installer` execution. Run against the isolated local smoke container (`http://127.0.0.1:18082`) once Docker Desktop restarts.
