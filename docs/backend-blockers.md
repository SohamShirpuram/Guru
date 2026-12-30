# Jana Seva 3.0 — Business Backend Blockers & Deferred Integrations

## Local Implementation Blockers
- None (AI model is mocked via `MOCK` mode per authorization).

## Deferred Production Integrations (Non-Blocking for Local Verification)
1. **Auth Steps 6–10:** Citizen/Guest login, Google OIDC, Officer activation/MFA, and GURU OAuth2 client-credentials machine tokens.
2. **GURU V3 FastAPI & Hugging Face:** Live inference endpoint and private HF model/dataset repositories.
3. **External Messaging Providers:** Live SMTP/HTTPS Email, DLT SMS, and Meta WhatsApp Business API.
4. **Private Cloud Object Storage & Malware Scanner:** S3-compatible object storage and ClamAV/scanner integration.
5. **Cloud Hosting:** Netlify, Render, Managed PostgreSQL, Upstash Redis.
