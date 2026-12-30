# Environment Variables Reference

| Variable | Required in `prod` | Purpose |
|---|---|---|
| `JANA_PG_HOST`, `JANA_PG_PORT`, `JANA_DATABASE` | Yes | PostgreSQL host, port, database name (`render.yaml` `fromDatabase`) |
| `JANA_DB_USER`, `JANA_DB_PASSWORD` | Yes | Runtime least-privilege DB user (`municipal_app`) |
| `JANA_MIGRATION_USER`, `JANA_MIGRATION_PASSWORD` | Yes | Flyway migration DB user (`municipal_migration`) |
| `SPRING_DATA_REDIS_HOST`, `PORT`, `USERNAME`, `PASSWORD`, `SSL_ENABLED` | Yes | Upstash Redis TLS connection |
| `JANA_PROD_KEYS` | Yes | Persistent RS256 RSA keypair (avoid regenerating on restart) |
| `JANA_JWT_ISSUER` | Yes | JWT issuer URI |
| `JANA_OTP_HMAC_SECRET` | Yes | Keyed HMAC secret for 6-digit email OTPs |
| `JANA_MFA_ENCRYPTION_KEY` | Yes | Encryption key for TOTP secrets |
| `JANA_AUDIT_HMAC_SECRET` | Yes | >= 32-char HMAC-SHA-256 key for `foundation.audit_chain` (`SecurityMonitorService`) |
| `JANA_ORIGINS` | Yes | Comma-separated exact HTTPS CORS origins |
| `SUPABASE_URL`, `SUPABASE_STORAGE_BUCKET`, `SUPABASE_SECRET_KEY` | Yes (for docs) | Private Supabase Storage (`GURU` bucket) |
| `GMAIL_CLIENT_ID`, `GMAIL_CLIENT_SECRET`, `GMAIL_REFRESH_TOKEN`, `GMAIL_SENDER_EMAIL` | Yes (for email OTP) | Gmail HTTPS API OAuth credentials |
| `TURNSTILE_ENABLED`, `TURNSTILE_SECRET_KEY` | No (`false` default) | Cloudflare Turnstile bot protection |
| `AUTH_EMAIL_OTP_ENABLED` | No (`true` default) | Enables email OTP login/verification |
| `AUTH_GOOGLE_ENABLED`, `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | No (`false` in Render) | Google OAuth 2.0 authorization-code flow |
| `AUTH_WEBAUTHN_ENABLED`, `JANA_WEBAUTHN_RP_ID`, `JANA_WEBAUTHN_ALLOWED_ORIGINS` | No (`false` default) | Passkey/WebAuthn settings |
| `AUTH_SMS_OTP_ENABLED`, `AUTH_WHATSAPP_OTP_ENABLED` | No (`false`) | Postponed providers |
| `CLAMAV_ENABLED`, `CLAMAV_HOST`, `CLAMAV_PORT` | No (`false` default) | Optional external ClamAV `zINSTREAM` scanner (`3310`) |
| `SEARCH_VECTOR_ENABLED` | No (`false` default) | Enables `pgvector` cosine similarity retrieval/duplicate matching when real embeddings are present |
| `GURU_AI_ENABLED`, `GURU_AI_MODE`, `GURU_AI_BASE_URL`, `GURU_AI_MODEL_ID`, `GURU_AI_API_TOKEN`, `GURU_AI_CLIENT_ID`, `GURU_AI_CLIENT_SECRET` | No (`false` default) | External GURU V3 AI service |
