# Security Exception Register

| ID | Component / Area | Condition / Limitation | Compensating Controls | Approval & Expiry |
|---|---|---|---|---|
| EXC-001 | Malware Scanning | Inline ClamAV daemon omitted from 512 MiB Render Free container (`CLAMAV_ENABLED=false`) | `DocumentService` fails closed (`503 SCANNER_UNAVAILABLE`) in `prod` on `UNAVAILABLE`, blocks downloading `QUARANTINED` docs, enforces 5 MB + MIME/magic-byte validation | Owner review required before enabling public citizen document downloads; expires post-hackathon |
| EXC-002 | Render Free Origin | Render Free cannot restrict ingress to Cloudflare IPs only | Independent backend `DistributedRateLimiter`, `TurnstileService`, JWT/session auth, and `Gateway` (`resolveClientIp` trusted proxies) limits | Re-evaluate on paid tier / custom domain; expires post-hackathon |
| EXC-003 | Cross-Origin Refresh Cookies | Netlify (`*.netlify.app`) and Render (`*.onrender.com`) have different eTLD+1 domains | `SameSite=None; Secure; HttpOnly` or shared custom domain | Owner domain decision required before public launch |
| EXC-004 | GURU V3 AI & Postponed Providers | `GURU_AI_ENABLED=false`, `AUTH_SMS_OTP_ENABLED=false`, `AUTH_WHATSAPP_OTP_ENABLED=false`, `AUTH_WEBAUTHN_ENABLED=false` | Disabled endpoints/providers require no credentials and fail closed | Re-verify upon external model/provider readiness |
| EXC-005 | OWASP ZAP Local Baseline | `ghcr.io/zaproxy/zaproxy:stable` (~1.5 GB) pull stalled >16m on local network | `DefenceInDepthSecurityIT`, `AuthorizationIT`, `SessionIT`, Semgrep (`104` rules), Trivy (`0` OS vulns) | Re-run ZAP once image pull completes or in CI |
