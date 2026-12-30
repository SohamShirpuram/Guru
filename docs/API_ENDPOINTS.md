# Jana Seva 3.0 — Complete API Endpoints Inventory (`/api/v1`)

## Public / Auth Endpoints (`Gateway` Explicit Allowlist)
| Method | Path | Auth | Purpose |
|---|---|---|---|
| `GET` | `/actuator/health` | Public | Minimal health check (`{"status":"UP"}`) |
| `POST` | `/api/v1/auth/citizen/register` | Public | Citizen email/password registration + Email OTP |
| `POST` | `/api/v1/auth/citizen/verify-email` | Public | Verify Email OTP & activate citizen account |
| `POST` | `/api/v1/auth/citizen/login` | Public | Citizen email + Argon2id password login |
| `POST` | `/api/v1/auth/citizen/otp/request` | Public | Request Email OTP for passwordless login |
| `POST` | `/api/v1/auth/citizen/otp/login` | Public | Passwordless Email OTP login |
| `POST` | `/api/v1/auth/password/forgot` | Public | Enumeration-safe password reset request |
| `POST` | `/api/v1/auth/password/reset` | Public | Single-use reset token consumption + session revocation |
| `POST` | `/api/v1/auth/guest/session` | Public | Issue restricted guest session & token |
| `POST` | `/api/v1/auth/privileged/login` | Public | Officer/Admin login (enforces mandatory MFA) |
| `POST` | `/api/v1/auth/officer/activate` | Public | Activate invited officer/admin account |
| `GET` | `/api/v1/auth/oauth/google/url` | Public | Generate Google OAuth2 URL + Redis state |
| `POST` | `/api/v1/auth/oauth/google/callback` | Public | Verify Google ID token (`email_verified=true`) & issue session |
| `POST` | `/api/v1/auth/refresh` | Cookie + CSRF | Atomic refresh token rotation & reuse detection |
| `POST` | `/api/v1/auth/machine/token` | Client Secret | GURU V3 OAuth2 Client Credentials (`300s` RS256 JWT) |

## Authenticated Auth & Session Endpoints (`HumanBearer` RS256 JWT)
| Method | Path | Authorization | Purpose |
|---|---|---|---|
| `GET` | `/api/v1/auth/me` | Authenticated Human / Guest | Safe current identity & session summary |
| `GET` | `/api/v1/auth/sessions` | Authenticated Human | List active device sessions |
| `GET` | `/api/v1/auth/login-history` | Authenticated Human | List recent login history |
| `DELETE` | `/api/v1/auth/sessions/{id}` | Authenticated Human | Revoke single device session |
| `POST` | `/api/v1/auth/logout` | Authenticated Human | Logout current session |
| `POST` | `/api/v1/auth/logout-all` | Authenticated Human | Logout all active sessions |
| `POST` | `/api/v1/auth/password/change` | Authenticated Human | Change password + revoke all sessions |
| `POST` | `/api/v1/auth/mfa/totp/enroll` | Authenticated Human | Enroll TOTP (AES-GCM encrypted secret) |
| `POST` | `/api/v1/auth/mfa/totp/confirm` | Authenticated Human | Confirm TOTP enrollment |
| `POST` | `/api/v1/auth/mfa/recovery/regenerate` | Authenticated Human | Generate 10 hashed single-use recovery codes |
| `POST` | `/api/v1/auth/officer/provision` | `@access.directory()` | Scoped officer/admin invitation |

## Business Endpoints (`jana.features.business-api-enabled=true`, Authenticated)
| Method | Path | Authorization | Purpose |
|---|---|---|---|
| `GET` | `/api/v1/categories` | Authenticated | List active municipal categories (`EN`/`MR`/`HI`) |
| `POST` | `/api/v1/grievances` | Authenticated Citizen | Idempotent grievance submission |
| `GET` | `/api/v1/grievances/{id}` | Owner | Get owned grievance |
| `GET` | `/api/v1/grievances/{id}/queue-position` | Owner | Get non-sensitive FIFO lane position |
| `GET` | `/api/v1/tracking/citizen/{publicRef}` | Owner | Track owned grievance by `publicRef` |
| `GET` | `/api/v1/search/grievances` | Authenticated | Scoped grievance search (Exact + FTS + `pg_trgm` + optional `pgvector` RRF) |
| `POST` | `/api/v1/applications` | Authenticated Citizen | Create Pipeline B municipal application draft |
| `GET` | `/api/v1/analytics/municipality/{municipalityId}` | `@access.directory()` | Scoped municipal analytics |
| `GET` | `/api/v1/openapi.json` | Authenticated | Lightweight OpenAPI 3.1 contract |
