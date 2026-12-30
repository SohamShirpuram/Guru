# Jana Seva 3.0 — API Gateway Architecture Guide

## 1. Embedded Incoming API Gateway (`Gateway.java`)
Jana Seva 3.0 uses an embedded Spring Security / servlet gateway (`com.janaseva.auth.security.Gateway`) rather than a separate microservice proxy so the backend stays within Render Free's 512 MiB memory limit.

- **Client IP Resolution (`Gateway.resolveClientIp`):** Evaluates `CF-Connecting-IP` and `X-Forwarded-For` only when `request.getRemoteAddr()` belongs to configured `trustedProxies`; untrusted remotes cannot spoof rate-limit or audit client IPs.
- **Standardized Gateway Error Envelope (`Gateway.error`):** Emits consistent JSON error responses without leaking stack traces or internal details.
- **Perimeter Controls:** Enforces default-deny endpoint authorization, JWT/session validation, distributed Redis rate limiting, correlation IDs, security headers, and strict request size/JSON depth limits.

## 2. Outgoing GURU AI Gateway (`GuruGatewayService.java`)
All calls from the Spring Boot backend to the external GURU V3 FastAPI inference service flow exclusively through `com.janaseva.ai.GuruGatewayService`:

- **Operating Modes:**
  - `DISABLED` (`GURU_AI_ENABLED=false`, default): Returns deterministic fallback (`fallbackResult`) with zero external network calls or credential requirements.
  - `MOCK` (`GURU_AI_MODE=MOCK`, blocked in `prod` by `MockAiGuard`): Returns deterministic synthetic assessment for local/dev testing.
  - `LIVE` (`GURU_AI_ENABLED=true`, `GURU_AI_MODE=LIVE`): Calls `GURU_AI_BASE_URL` with `GURU_AI_MODEL_ID` and `Authorization: Bearer <GURU_AI_API_TOKEN>`.
- **SSRF & Timeout Protection:** `callLive(...)` validates `GURU_AI_BASE_URL` via `OutboundUrlValidator.validateHttpsPublic(...)` before issuing any outbound HTTP request, enforces bounded timeouts, and degrades safely to `fallbackResult` on failure.
- **Testability:** `setClientForTest(RestClient)` allows deterministic `MockRestServiceServer` integration testing (`ConventionalSearchAndGatewayIT`).
