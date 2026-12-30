# Incremental authentication hardening — NOT READY FOR DEPLOYMENT

Changes in this patch: bind OTP receipt consumption atomically to channel and destination hash; sanitize OTP exception messages; add bearer header and HTTP methods to exact-origin CORS; make OSV retry loop compatible with Windows PowerShell 5.1. Added regression assertions for mismatched receipt destination and channel. Existing gateway default-deny and business API disabled remain unchanged.

Static inspection only. Maven and Docker unavailable in this environment; no new Java tests executed. Existing 103-test report is historical, not proof of this patch. No live providers contacted. No migration or render.yaml changed.

Remaining: implement citizen registration/login and account activation with verified OTP receipt, Argon2id password flows, Google OAuth, officer/admin provisioning and MFA, GURU service token issuance, session activity handling, endpoint-level authorization and business API exposure, audit and integration tests. Render Blueprint currently maps migration and runtime roles to same database owner; resolve least privilege before deployment. Verify internal database hostname TLS certificate compatibility without weakening TLS. Confirm Gmail delivery, Upstash TLS, Supabase private access and final origins. No public deployment until these pass.

Apply only after reviewing diff against local working tree. Run from backend: .\mvnw.cmd -B -ntp verify (Docker running for Testcontainers). Do not overwrite newer local changes.
