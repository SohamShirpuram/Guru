# Security Control Inventory

| Control Area | Implementation | Status |
|---|---|---|
| Default-Deny API Gateway | `Gateway.java` (`.anyRequest().denyAll()`, explicit `/api/v1/auth/**` & `/actuator/health`) | Implemented and verified |
| Security HTTP Headers | `Gateway.java` (`CSP`, `Referrer-Policy`, `Permissions-Policy`) | Implemented and verified |
| Request & Upload Limits | `application.yml` (`8KB` header, `2MB` form post, `5MB` file, `6MB` multipart) | Implemented and verified |
| Distributed Rate Limiter | `DistributedRateLimiter.java` (Redis Lua atomic window, fail-closed/open) | Implemented and verified |
| Cloudflare Turnstile CAPTCHA | `TurnstileService.java` (action/hostname/replay/prod dummy check) | Implemented (mock-verified; live keys deferred) |
| SSRF Outbound Guard | `OutboundUrlValidator.java` | Implemented and verified |
| Tamper-Evident Audit Chain | `SecurityMonitorService.java` + `V17__security_monitoring_and_audit_chain.sql` | Implemented and verified |
| Argon2id, RS256 JWT, Refresh Rotation | Auth layer services & `SessionIT` / `IdentityIT` | Implemented and verified |
| Email OTP (Keyed HMAC, Atomic) | OTP services & `OtpIT` | Implemented and verified |
| Privileged TOTP MFA | `MfaService` (WebAuthn disabled via `AUTH_WEBAUTHN_ENABLED=false`) | Implemented and verified |
| Least-Privilege DB Roles | `render.yaml` + `application.yml` (`municipal_app` vs `municipal_migration`) | Implemented (manual grant step documented for Render DB) |
| CI/CD Security Pipeline | `.github/workflows/security.yml` (Maven verify, CycloneDX SBOM, Gitleaks, Trivy) | Implemented (runs on GitHub Actions) |
| Local DevSecOps Scripts | `infra/security-verify.ps1`, `infra/backup-export.ps1`, `backend/scan.ps1` | Implemented |
| ClamAV Malware Scanning | Pluggable quarantine contract | Deferred due to 512MB Render Free limit |
| GURU V3 AI Live Integration | `GURU_AI_ENABLED=false` | Deferred due to external dependency |
