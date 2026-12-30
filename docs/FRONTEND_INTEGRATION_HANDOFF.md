# Frontend Integration Handoff (Netlify + React/Vite)

## 1. Backend Base URL & Status
- **Hosting Target:** Render Free (`render.yaml`, port `${PORT:8080}`, health check `/actuator/health`).
- **Live URL:** Pending owner deployment on Render.
- **CORS:** Strict origin allowlist via `JANA_ORIGINS` (comma-separated exact `https://` origins). Wildcard origins with credentials are rejected by [Gateway.java](file:///C:/Projects/GURU/backend/src/main/java/com/janaseva/auth/security/Gateway.java).

## 2. Required Headers & Cookies
- **Allowed Headers:** `Content-Type`, `Authorization`, `X-CSRF-TOKEN`, `X-Correlation-ID`.
- **Allowed Methods:** `GET`, `POST`, `PUT`, `PATCH`, `DELETE`, `OPTIONS`.
- **Cookies:** Refresh tokens use `HttpOnly`, `Secure` cookies. Cross-origin Netlify (`*.netlify.app`) to Render (`*.onrender.com`) requires `SameSite=None`; for production reliability under third-party cookie blocking, host frontend and backend under a shared custom domain.

## 3. Bot Protection & Disabled Features
- **Turnstile:** Controlled by `TURNSTILE_ENABLED` (`false` until Cloudflare site/secret keys are configured).
- **Disabled / Pending:** `AUTH_SMS_OTP_ENABLED=false`, `AUTH_WHATSAPP_OTP_ENABLED=false`, `AUTH_WEBAUTHN_ENABLED=false`, `GURU_AI_ENABLED=false`.
