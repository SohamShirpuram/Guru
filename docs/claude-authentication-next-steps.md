# Jana Seva 3.0 (GURU V3) — Next Steps & Readiness Roadmap

**Audit Date:** 2026-12-30  
**Current Verified Baseline:** Milestones 1–5 (`V1`–`V7`, 88/88 tests passing)

---

## 1. Recommended Remediation Order (Before / During Step 6)

1. **Preserve & Commit Verified Baseline (Operator Decision):** Review and commit the verified Steps 1–5 foundation on `feature/authentication-layer` before starting Step 6 so future diffs stay cleanly isolated.
2. **Fix `backend/scan.ps1` (Low):** Replace `-MaximumRetryCount 2` with a standard retry loop so OSV scanning works in Windows PowerShell 5.1 as well as PowerShell 7+.
3. **Wire `HumanSessions.touch()` in Step 6 (Medium):** Ensure meaningful authenticated endpoints advance `last_activity` while keeping `/api/v1/auth/refresh` non-extending.
4. **Update `Gateway` CORS & Error Mapping in Step 6 (Low):** Allow `Authorization` header (and needed HTTP methods) in `Gateway.java` for exact HTTPS origins, and ensure future `OtpService` HTTP controllers never expose `OtpException.getMessage()` details.

---

## 2. Next Authorized Milestone

- **Milestone 6 — Citizen and Guest Authentication:**
  - Implement `/api/v1/auth/**` controllers for citizen registration, email/mobile + password login, passwordless OTP login (consuming `OtpService` single-use `OtpVerificationResult` receipts), Google OIDC (`issuer`, `audience`, `signature`, `nonce`, `state`, verified linking), and restricted guest sessions for minor complaints.
  - Keep `Gateway` default-deny for all unimplemented routes.

---

## 3. Environment Readiness & External Providers

| Capability | Dev / Local | Demo (72h) | Production | Cost / Manual Action |
|---|---|---|---|---|
| **PostgreSQL 17 & Redis 7** | Ready (`compose.yaml` loopback) | Needs managed Postgres + TLS Redis | Needs hardened HA Postgres + TLS Redis | Free tier / low-cost hosting; apply `V1`–`V7` with backup first |
| **RS256 Signing Keys** | Ephemeral / local test dir | Generate 2048+ RSA `active.pk8` + `*.spki` | HSM / secret-mounted `JANA_PROD_KEYS` + `JANA_JWT_ISSUER` | Free (`openssl`); mandatory for `prod` profile |
| **OTP HMAC Secret** | Ephemeral in dev/test | Set 32+ char `JANA_OTP_HMAC_SECRET` | Secret manager `JANA_OTP_HMAC_SECRET` | Mandatory for `prod` profile |
| **Email OTP** | Local Mailpit / `MockOtpDeliveryAdapter` | SMTP provider with STARTTLS/SSL | Verified domain + SPF/DKIM/DMARC | Usually free tier available |
| **SMS OTP (India)** | `MockOtpDeliveryAdapter` (`mock-enabled=true`) | HTTPS SMS gateway | DLT registration + approved `dlt-template-id` | Paid per SMS + DLT registration |
| **WhatsApp OTP** | `MockOtpDeliveryAdapter` | Meta WhatsApp Business API | Approved `AUTHENTICATION` template | Paid per conversation |
| **Google OIDC** | Pending Step 6 | Google Cloud OAuth Client ID/Secret | Verified OAuth consent screen | Free |
| **GURU FastAPI / HF** | Mocked only (`PipelinePolicy`) | Separate FastAPI host | Private HF repos + fine-grained tokens | Separate GPU/CPU hosting |
