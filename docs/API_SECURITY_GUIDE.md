# API Security Guide

## 1. Gateway & Transport Rules
- All API routes are versioned under `/api/v1/**`.
- `Gateway.java` enforces `.anyRequest().denyAll()` after explicit allowlists (`/api/v1/auth/**`, `/actuator/health`) and authenticated `/api/v1/**` routes.
- CORS uses `JANA_ORIGINS` with explicit methods (`GET, POST, PUT, PATCH, DELETE, OPTIONS`) and headers (`Authorization, Content-Type, X-CSRF-TOKEN, X-Correlation-ID`). Wildcard origins with credentials are prohibited.

## 2. Request & Payload Limits (`application.yml`)
- `server.max-http-request-header-size: 8KB`
- `server.tomcat.max-http-form-post-size: 2MB`
- `spring.servlet.multipart.max-file-size: 5MB`
- `spring.servlet.multipart.max-request-size: 6MB`
- `server.tomcat.connection-timeout: 5s`
- `spring.mvc.async.request-timeout: 10s`

## 3. Rate Limiting (`DistributedRateLimiter`)
Fail-closed (`503` if Redis is unavailable) for security-sensitive categories:
`AUTH_LOGIN`, `OTP_SEND`, `OTP_VERIFY`, `PASSWORD_RESET`, `MFA_VERIFY`, `GRIEVANCE_SUBMIT`, `DOCUMENT_UPLOAD`, `AI_REQUEST`, `ADMIN_OP`.
Fail-open for read-only `DOCUMENT_DOWNLOAD` and `SEARCH`. Exceeding thresholds returns HTTP `429`.

## 4. Bot Protection (`TurnstileService`)
Controlled by `TURNSTILE_ENABLED` (default `false` until Cloudflare widget keys are provisioned). In production (`prod` profile), dummy secret keys and `XXXX.DUMMY.TOKEN` values are rejected. Token replay is blocked for 5 minutes via Redis.
