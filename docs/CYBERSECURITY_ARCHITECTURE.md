# Jana Seva 3.0 / GURU V3 — Cybersecurity Architecture

## 1. Architecture Overview
The backend is a Java 21 / Spring Boot 4.x modular monolith (`com.janaseva`) enforcing defence-in-depth across transport, API gateway, authentication, authorization, persistence, outbound integrations, and auditability.

## 2. Security Layers
1. **Transport & Edge (Cloudflare + Render):** TLS termination, HSTS/HTTPS-only production URLs, and Cloudflare Turnstile (`TurnstileService`, gated by `TURNSTILE_ENABLED`).
2. **Gateway & HTTP Hardening (`Gateway.java` & `application.yml`):**
   - Default-deny Spring Security filter chain (`.anyRequest().denyAll()`).
   - Explicit allowlist for `/api/v1/auth/**` and `/actuator/health` (`show-details: never`).
   - Strict CORS allowlist (`JANA_ORIGINS`), no wildcard origin with credentials.
   - Security headers: `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'`, `Referrer-Policy: strict-origin-when-cross-origin`, `Permissions-Policy: geolocation=(), microphone=(), camera=()`.
   - Request size limits: `max-http-request-header-size: 8KB`, `max-http-form-post-size: 2MB`, `max-file-size: 5MB`, `max-request-size: 6MB`.
3. **Authentication & Session Layer:**
   - RS256 JWT (15-minute access tokens, persistent `JANA_PROD_KEYS`), opaque hashed refresh tokens with rotation and reuse detection, 15-minute inactivity timeout, Argon2id password hashing, keyed HMAC-SHA-256 6-digit email OTP (`AUTH_EMAIL_OTP_ENABLED=true`), mandatory TOTP MFA for privileged roles, and disabled SMS/WhatsApp/incomplete WebAuthn flags.
4. **Distributed Rate Limiting (`DistributedRateLimiter`):**
   - Atomic Redis Lua sliding-window counter per `Category` with explicit fail-closed policies (`AUTH_LOGIN`, `OTP_SEND`, `OTP_VERIFY`, `PASSWORD_RESET`, `MFA_VERIFY`, `GRIEVANCE_SUBMIT`, `DOCUMENT_UPLOAD`, `AI_REQUEST`, `ADMIN_OP`) and fail-open policies (`DOCUMENT_DOWNLOAD`, `SEARCH`).
5. **Outbound SSRF Protection (`OutboundUrlValidator`):**
   - Blocks non-HTTPS schemes, embedded `userinfo`, loopback, link-local (`169.254.0.0/16`), RFC1918 private networks, multicast, and non-allowlisted hosts.
6. **Persistence & Least Privilege (`V17` + `render.yaml`):**
   - Separate Flyway migration identity (`municipal_migration`) and runtime identity (`municipal_app`).
   - Append-only `foundation.security_detections` and `foundation.audit_chain` tables (`SELECT, INSERT` only for `municipal_app`).
7. **Tamper-Evident Security Monitoring (`SecurityMonitorService`):**
   - Records security detections and chains every event with keyed `HmacSHA256` (`JANA_AUDIT_HMAC_SECRET`, mandatory >=32 chars in `prod`).
