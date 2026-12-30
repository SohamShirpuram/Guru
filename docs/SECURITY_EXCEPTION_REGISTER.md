# Security Exception Register

| ID | Component / Area | Condition / Limitation | Compensating Controls | Approval & Expiry |
|---|---|---|---|---|
| EXC-001 | Malware Scanning | Inline ClamAV daemon omitted from 512 MiB Render Free container | 5 MB size cap, MIME + magic-byte signature validation, private Supabase bucket `GURU`, `Content-Disposition: attachment` | Owner review required before enabling public citizen document downloads; expires at post-hackathon infra upgrade |
| EXC-002 | Render Free Origin | Render Free cannot restrict ingress to Cloudflare IPs only | Independent backend `DistributedRateLimiter`, `TurnstileService`, JWT/session auth, and `Gateway` limits enforced in Spring Boot | Re-evaluate on custom domain / paid tier; expires post-hackathon |
| EXC-003 | Cross-Origin Refresh Cookies | Netlify (`*.netlify.app`) and Render (`*.onrender.com`) have different eTLD+1 domains | Use `SameSite=None; Secure; HttpOnly` or host both under a shared custom domain | Owner domain decision required before public launch |
| EXC-004 | GURU V3 AI & Postponed Providers | `GURU_AI_ENABLED=false`, `AUTH_SMS_OTP_ENABLED=false`, `AUTH_WHATSAPP_OTP_ENABLED=false`, `AUTH_WEBAUTHN_ENABLED=false` | Disabled endpoints/providers do not require credentials and fail closed | Re-verify upon external model/provider readiness |
