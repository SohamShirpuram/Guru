# GURU V3 FastAPI Integration Handoff (`Module 16`)

- **Gateway Class:** `com.janaseva.ai.GuruGatewayService`
- **Modes (`jana.features.ai-mode`):** `MOCK` (dev/test only; blocked in `prod` by `MockAiGuard`), `LIVE` (FastAPI), `DISABLED` (safe fallback).
- **Endpoint Contract:** `POST {jana.ai.base-url}/internal/v1/assess`
  - **Headers:** `Content-Type: application/json`, `X-Correlation-ID: <uuid>`, *(future Auth Step 10: `Authorization: Bearer <GURU_SERVICE_JWT>`)*
  - **Request Body:** `{"capability": "<CAPABILITY_ENUM>", "input": "<minimized_text_max_32KB>"}`
  - **Expected Response:** `{"modelVersion": "qwen3-4b-...", "confidence": 0.0..1.0, ...}`
- **Timeouts & Resilience:** `jana.ai.timeout-ms=3000`, `ResilienceExecutor` (2 bounded retries, circuit breaker opens after 3 consecutive failures for 30s, returns `FALLBACK` with `humanReviewRequired=true`).
- **Prohibited Inputs:** Passwords, OTPs, JWTs, refresh tokens, and DB credentials are rejected before any outbound call.
