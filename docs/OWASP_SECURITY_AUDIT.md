# OWASP Security Audit Summary

## OWASP Top 10 & API Security Top 10 Alignment
- **API1 Broken Object Level Authorization (BOLA):** Mitigated via UUID identifiers, citizen ownership checks, and ward/department ABAC across grievance, draft, queue, and document services.
- **API2 Broken Authentication:** Mitigated via RS256 JWT (15m TTL), opaque hashed refresh tokens with reuse detection, Argon2id, keyed HMAC email OTP (5-attempt / 5m TTL / 60s resend), and mandatory TOTP for privileged accounts.
- **API3 Broken Object Property Level Authorization:** Mitigated via strict DTOs (no direct entity binding) and explicit server-side severity/routing validation.
- **API4 Unrestricted Resource Consumption:** Mitigated via `DistributedRateLimiter` (Redis Lua), Tomcat thread cap (`32`), `max-http-request-header-size: 8KB`, `max-http-form-post-size: 2MB`, `max-file-size: 5MB`, and Hikari pool cap (`4`).
- **API5 Broken Function Level Authorization:** Mitigated via default-deny `Gateway` and role-based method/endpoint restrictions (`SUPER_ADMIN`, `MUNICIPAL_ADMIN`, `SECURITY_ADMIN`, `DEPARTMENT_HEAD`, `SECTION_HEAD`, `OFFICER`, `CITIZEN`, `GUEST`, `GURU_SERVICE`).
- **API7 Server Side Request Forgery (SSRF):** Mitigated via `OutboundUrlValidator.validateHttpsPublic` blocking non-HTTPS, userinfo, loopback, link-local, RFC1918, and non-allowlisted hosts.
- **API8 Security Misconfiguration:** Mitigated via `spring.profiles.default=prod`, `hibernate.ddl-auto=validate`, `actuator` restricted to `health` (`show-details: never`), strict CORS allowlist, and non-root Docker user (`uid 10001`).
- **API9 Improper Inventory Management:** Mitigated via `/api/v1/**` versioning and disabled postponed providers (`AUTH_SMS_OTP_ENABLED=false`, `AUTH_WHATSAPP_OTP_ENABLED=false`, `GURU_AI_ENABLED=false`).

## Disclaimer
This audit reflects internal engineering controls and automated integration test verification. It is not a formal third-party penetration test or compliance certification.
