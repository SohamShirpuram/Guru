# Data Protection Guide

## 1. Secrets & Cryptography
- **Passwords:** Argon2id hashing; no plaintext storage or logging.
- **OTP:** Cryptographically random 6-digit codes hashed with keyed HMAC (`JANA_OTP_HMAC_SECRET`).
- **MFA TOTP Secrets:** Encrypted at rest using `JANA_MFA_ENCRYPTION_KEY`.
- **JWT:** RS256 asymmetric signing with persistent `JANA_PROD_KEYS`.
- **Audit Chain:** Keyed `HmacSHA256` chaining via `JANA_AUDIT_HMAC_SECRET` (>= 32 chars in `prod`).

## 2. Database Least Privilege
- Flyway migrations run under `municipal_migration` (`JANA_MIGRATION_USER`).
- Application runtime connects as `municipal_app` (`JANA_DB_USER`), which holds `SELECT, INSERT` only on `foundation.security_detections` and `foundation.audit_chain` (`V17`).
- `hibernate.ddl-auto` is locked to `validate` in production.

## 3. Sensitive Data Redaction
- Error responses suppress stack traces (`trace` excluded).
- Logs never emit passwords, OTPs, refresh tokens, private keys, or raw document bytes.
- `.gitignore` excludes `.env*` (except `.env.example`), `*.pem`, `*.key`, `*.pk8`, `*.dpapi`, `*.bak`, and `.local/`.
