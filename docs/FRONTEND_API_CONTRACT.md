# Frontend API Contract Summary

See [API_ENDPOINTS.md](file:///C:/Projects/GURU/docs/API_ENDPOINTS.md) and [frontend-integration-contract.md](file:///C:/Projects/GURU/docs/frontend-integration-contract.md) for detailed DTO schemas.

## 1. Public Endpoints (`Gateway.java`)
- `GET /actuator/health` → `{"status":"UP"}`
- `POST /api/v1/auth/citizen/register`
- `POST /api/v1/auth/citizen/verify-email`
- `POST /api/v1/auth/citizen/login`
- `POST /api/v1/auth/citizen/otp/request`
- `POST /api/v1/auth/citizen/otp/login`
- `POST /api/v1/auth/password/forgot`
- `POST /api/v1/auth/password/reset`
- `POST /api/v1/auth/guest/session`
- `POST /api/v1/auth/privileged/login`
- `POST /api/v1/auth/officer/activate`
- `POST /api/v1/auth/mfa/totp/confirm-initial`
- `POST /api/v1/auth/refresh`
- `POST /api/v1/auth/machine/token`
- `GET /api/v1/auth/oauth/google/url`
- `GET /api/v1/auth/oauth/google/callback`

## 2. Authenticated Business Endpoints (`/api/v1/**`)
- All `/api/v1/**` routes not listed above require authentication and CSRF protection where applicable; unmatched routes are denied (`401`/`403`).
- Error responses use `{"status":<code>}` or `{"status":<code>,"code":"...","message":"..."}` without stack traces.
