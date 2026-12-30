# Jana Seva 3.0 — Authentication Layer Audit

**Audit Date:** 2026-12-30 | **Migrations:** `V1`–`V16`

## 1. Verified Authentication Capabilities
- **Phase 0 Hardening:** `RedisOtpStore` binds verification receipts to `channel`, `destHash`, `purpose`, `userId`, `transactionId`, and `audience`; `OtpService` returns sanitized error messages without leaking internal Redis outcomes; `Gateway` CORS allows `Authorization`, `Content-Type`, `X-CSRF-TOKEN`, `X-Correlation-ID` for exact HTTPS origins; `backend/scan.ps1` runs on Windows PowerShell 5.1.
- **Citizen & Guest Auth (`AuthService`, `AuthController`):** Email/password registration + Email OTP verification, password & passwordless Email OTP login, enumeration-safe forgot password, single-use 15-min reset tokens, restricted guest sessions (`POST /api/v1/auth/guest/session`).
- **Password Security (`PasswordService`, `V16`):** Argon2id (`salt=16`, `hash=32`, `p=1`, `m=19456` / 19 MiB, `t=2`), min 12 chars (citizen/officer) / 15 chars (admin), mandatory `currentPassword` verification + 5-fail 15m brute-force lockout + `MFA` assurance check for privileged accounts + automatic session revocation on change/reset.
- **Privileged Auth & MFA (`MfaService`, `AuthService`):** Scoped officer/admin provisioning (`account_invitations`), deadlock-free initial TOTP enrollment on activation (`POST /api/v1/auth/mfa/totp/confirm-initial`), mandatory TOTP/recovery code on `POST /api/v1/auth/privileged/login`, 10 single-use SHA-256 recovery codes (regeneration requires `currentPassword` + `MFA` assurance).
- **WebAuthn / Passkeys Decision:** Explicitly disabled (`AUTH_WEBAUTHN_ENABLED=false`) pending a full CBOR/COSE WebAuthn4J integration post-hackathon; mandatory TOTP + recovery codes remain enforced for all privileged users.
- **Google OAuth (`AuthService`):** Standard authorization-code + PKCE (`S256`) + `nonce` flow (`GET /api/v1/auth/oauth/google/url` -> `GET /api/v1/auth/oauth/google/callback`). Disabled in `render.yaml` (`AUTH_GOOGLE_ENABLED=false`) until final domains & credentials are configured.
- **GURU Machine Auth (`MachineAuthService`):** 5-min (`300s`) RS256 service JWTs (`GURU_API` / `JANA_CALLBACK`) verified via `SECURITY DEFINER` `foundation.verify_service_secret(...)`.
- **Postponed Providers:** `AUTH_SMS_OTP_ENABLED=false`, `AUTH_WHATSAPP_OTP_ENABLED=false`, `GURU_AI_ENABLED=false`.
