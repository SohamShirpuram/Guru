# Jana Seva 3.0 / GURU V3 — STRIDE Threat Model

| Asset / Flow | Threat (STRIDE) | Severity | Existing Mitigations | Residual Risk / Notes |
|---|---|---|---|---|
| Citizen & Officer Auth | Spoofing / Brute Force / Credential Stuffing | High | Argon2id hashing, `DistributedRateLimiter` (`AUTH_LOGIN`, `OTP_*`, fail-closed), `TurnstileService` (when enabled), keyed OTP HMAC + 5-attempt cap | Turnstile requires Cloudflare widget/keys at deployment |
| JWT & Refresh Sessions | Spoofing / Token Theft / Replay | Critical | RS256 persistent keys, 15m access TTL, opaque hashed refresh rotation + reuse detection, 15m idle timeout | Cross-origin cookie restrictions if Netlify & Render use different eTLD+1 |
| Privileged Admin & Officer Flows | Elevation of Privilege | Critical | Default-deny `Gateway`, `@PreAuthorize` RBAC + ward/dept ABAC, mandatory TOTP MFA, no public admin/officer registration | Initial admin must be provisioned securely out-of-band |
| Grievance & Queue APIs | Tampering / IDOR / Replay | High | Immutable UUIDs, ownership/jurisdiction checks, DB-authoritative sequential queue lanes, idempotency keys | Continuous regression testing required on new endpoints |
| Document Uploads (Supabase) | Tampering / Malicious Upload / Info Disclosure | High | 5MB limit, MIME + magic-byte signature validation, private bucket `GURU`, backend-mediated signed URLs | Active antivirus (ClamAV) deferred; exceeds 512MB Render Free RAM |
| Outbound HTTP (Gmail, OAuth, Supabase, GURU) | SSRF / Data Exfiltration | High | `OutboundUrlValidator.validateHttpsPublic` (HTTPS-only, blocks RFC1918/loopback/link-local, host allowlist) | Must be invoked by every future outbound client |
| PostgreSQL & Audit Logs | Tampering / Repudiation | High | `municipal_app` vs `municipal_migration` separation, `V17` append-only `audit_chain` with `HmacSHA256` | DB superuser compromise mitigated only by external WORM log shipping |
| GURU V3 AI Pipeline | Elevation / Prompt Injection | High | `GURU_AI_ENABLED=false` by default, dedicated service scopes, backend-validated severity/routing, citizen confirmation required | Live AI integration deferred until model availability |
| Render Free Origin | DoS / Direct Origin Bypass | Medium | Backend rate limiter + request/header size limits + 32-thread Tomcat cap | Render Free cannot block non-Cloudflare IPs at network firewall |
