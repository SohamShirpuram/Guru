# Step 4 human JWT and session contract

## Architecture and trust boundary

Human authentication sessions are managed by package-private `com.janaseva.auth.rbac.HumanSessions`, `HumanKeys`, `BrowserTokens`, `RefreshLimit`, and the Spring Security filter `HumanBearer` wired via `SessionSecurity` into `Gateway`.

- **Authoritative store**: PostgreSQL 17 (`foundation` schema, migration `V6__human_sessions.sql`) is the single source of truth for sessions, refresh token digests, token families, trusted devices, login history, signing key metadata, and security events.
- **No production login endpoints**: Step 4 implements the internal session and token engine only. `Gateway` continues to permit only `GET /actuator/health` and `.anyRequest().denyAll()`. No citizen registration, password verification, OTP delivery, Google OAuth, or MFA enrollment is exposed.
- **Future authentication provider boundary**: `HumanSessions.open(Authentication, Method, boolean, String)` is package-private and requires a verified `Actor` with `Kind.HUMAN`, `status == "ACTIVE"`, `session() == null`, and matching `credential_version` in PostgreSQL. Bearer-authenticated contexts (`session() != null`) and `Kind.SERVICE` actors are unconditionally rejected.

## Database schema (`V6__human_sessions.sql`)

| Table | Purpose | Key constraints |
|---|---|---|
| `trusted_devices` | Per-user device metadata | `description IN ('Browser','Mobile','Other')`, `UNIQUE (id, user_id)` |
| `user_sessions` | Authoritative session state | `status IN ('ACTIVE','EXPIRED','REVOKED')`, 15-minute `guard_session()` trigger, composite FK to `trusted_devices(id, user_id)` |
| `token_families` | 1:1 refresh family per session | `session_id UNIQUE REFERENCES user_sessions(id)`, `revoked_at` |
| `refresh_tokens` | Single-use SHA-256 token digests | `digest bytea UNIQUE` (32 bytes), partial unique index `one_live_refresh` where `consumed_at IS NULL AND revoked_at IS NULL` |
| `login_history` | Immutable login audit rows | `session_id UNIQUE`, FK `(session_id, user_id) REFERENCES user_sessions(id, user_id)` |
| `signing_key_metadata` | Registered RSA verification keys | `kid` URL-safe Base64 SHA-256 fingerprint, `retired_at` for emergency retirement |
| `security_events` | Structured security event log | Fixed `reason` allowlist, `correlation_id`, UTC `occurred_at`, `INSERT`-only for `municipal_app` |

`municipal_app` has `SELECT, INSERT` on session/token tables, `INSERT`-only on `security_events`, and column-restricted `UPDATE` on `user_sessions(status, reason, revoked_at, last_activity, last_refresh)`, `token_families(revoked_at)`, and `refresh_tokens(consumed_at, revoked_at)`. No raw access tokens, raw refresh tokens, or private keys are persisted.

## Signing key management (`HumanKeys`)

- **Algorithm**: `RS256` (`JWSAlgorithm.RS256`) only; minimum 2048-bit RSA keys.
- **Key identifier (`kid`)**: URL-safe Base64 (no padding) SHA-256 digest of the X.509 SPKI public key.
- **Key loading**:
  - `prod` profile requires `JANA_PROD_KEYS` (directory with `active.pk8` PKCS#8 private key and optional `*.spki` retained public keys) and `JANA_JWT_ISSUER` (`https://<host>`). Missing or invalid keys fail startup.
  - `dev` (`JANA_DEV_KEYS`) and `test` (`JANA_TEST_KEYS`) are isolated from production keys.
  - Never fetches JWKS from token-controlled URLs; never logs private key material.
- **Rotation and emergency retirement**: Adding prior public keys as `*.spki` alongside a new `active.pk8` retains verification for outstanding valid tokens (up to 15 minutes). Setting `signing_key_metadata.retired_at` immediately rejects tokens signed by that `kid` and blocks new issuance.

## Access JWT claims and validation

- **Lifetime**: 900 seconds (15 minutes) from `iat` (`exp == iat + 900`). Clock skew tolerance: +5 seconds on `iat`.
- **Header**: Exact parameter set `{"alg":"RS256","kid":"<kid>","typ":"at+jwt"}`.
- **Claims**: Exact set `iss`, `sub` (user UUID), `aud` (`["janaseva-human-api"]`), `iat`, `exp`, `jti` (UUID), `sid` (session UUID). No roles, permissions, PII, passwords, OTPs, or refresh tokens are embedded.
- **Validation (`HumanBearer` + `HumanSessions.authenticate`)**:
  1. Parses and verifies RS256 signature, header, claims, and expiry in `HumanKeys.verify`.
  2. Checks `signing_key_metadata.retired_at IS NULL` for `kid`.
  3. Acquires per-user `pg_advisory_xact_lock` and verifies `user_sessions.status = 'ACTIVE'`, `users.status = 'ACTIVE'`, `users.credential_version = user_sessions.credential_version`, `token_families.revoked_at IS NULL`, and `now < last_activity + 15m`.
  4. Constructs an `Actor(Kind.HUMAN, ...)` with empty authorities; Step 3 `Access` / `PolicyStore` resolves current roles, permissions, and jurisdiction live from PostgreSQL on every authorization check.
  5. Database errors fail closed (`401` at `HumanBearer`).

## Refresh token rotation and reuse detection

- **Format**: 256-bit `SecureRandom` opaque token encoded as 43-character URL-safe Base64 (no padding); stored only as SHA-256 digest.
- **Atomic rotation (`HumanSessions.rotate`)**:
  1. Acquires per-user `pg_advisory_xact_lock` in a `REQUIRES_NEW` `READ_COMMITTED` PostgreSQL transaction.
  2. Validates active session, active user, matching `credential_version`, unrevoked `token_family`, and 15-minute inactivity deadline.
  3. If the presented digest has `consumed_at IS NOT NULL`, revokes the entire session and `token_family` with reason `REUSE` and emits `REUSE` + `REVOKED` security events.
  4. Checks Redis `RefreshLimit` (fail-closed, 30 requests / 60s per session).
  5. Atomically updates `refresh_tokens.consumed_at` (`WHERE consumed_at IS NULL AND revoked_at IS NULL`), updates `user_sessions.last_refresh`, emits `REFRESH`, and issues a new refresh token + 15-minute access JWT.
- **Client single-flight requirement**: Browser clients must serialize refresh calls (single-flight) per session; concurrent refresh attempts with the same token result in one successor and immediate `REUSE` revocation on the racing duplicate.

## Session lifecycle and inactivity

- **Limits**: Unlimited simultaneous sessions per user; unlimited maximum continuously active session duration.
- **Inactivity**: 15 minutes (`900` seconds) from `last_activity`.
- **Activity policy**: Only meaningful authenticated user actions (e.g., `remove` device) update `last_activity` via `greatest(last_activity, now())`. Background `rotate()` updates `last_refresh` only and does **not** extend `last_activity`.
- **Remember-me**: Controls browser refresh cookie persistence (`Max-Age=2592000` for 30 days vs session cookie when false). It never bypasses 15-minute inactivity, account suspension, or MFA requirements.
- **Revocation**: `logout(false)` revokes the current session (`LOGOUT`); `logout(true)` revokes all active sessions for the user (`LOGOUT_ALL`); `remove(target)` revokes a selected own session (`DEVICE`).

## Browser token transport and security

- **Access JWT**: Returned in memory only; never persisted in cookies, `localStorage`, or query parameters.
- **Refresh cookie (`BrowserTokens`)**: `__Secure-jana-refresh`, `Secure`, `HttpOnly`, `SameSite=Strict`, `Path=/api/v1/auth`, host-only (no `Domain`). `Cache-Control: no-store` on token responses. Logout sets `Max-Age=0`.
- **CORS & CSRF**: `Gateway` enforces exact `https://` `JANA_ORIGINS` with `allowCredentials(true)` and active Spring Security CSRF protection on state-changing requests.

## Redis failure policy (`RefreshLimit`)

- Redis 7 is used strictly for non-authoritative distributed refresh rate limiting (`refresh:{sessionId}`, 30 req / 60s via atomic Lua `INCR` + `EXPIRE`).
- **Fail-closed**: If Redis is unreachable or throws a `RuntimeException`, `RefreshLimit.allow` returns `false`, blocking refresh rotation without affecting PostgreSQL session authority or restoring revoked sessions.
- Compatible with future Upstash Redis TLS deployment without code changes.

## Deferred session API contracts

The following REST endpoints are designed and reserved under `/api/v1/auth/**` (with `BrowserTokens` path `/api/v1/auth` and `Gateway` CSRF/CORS protection), and remain denied (`.anyRequest().denyAll()`) until Step 5+ authentication providers are approved:

- `POST /api/v1/auth/refresh` — Rotate refresh cookie, return fresh access JWT + `Set-Cookie`.
- `POST /api/v1/auth/logout` — Revoke current session and clear `__Secure-jana-refresh`.
- `POST /api/v1/auth/logout-all` — Revoke all active sessions for the authenticated user.
- `GET /api/v1/auth/me` — Return current authenticated actor and session summary.
- `GET /api/v1/auth/sessions` — List own active device sessions (`HumanSessions.devices()`).
- `DELETE /api/v1/auth/sessions/{sessionId}` — Revoke selected own session (`HumanSessions.remove(id)`).
- `GET /api/v1/auth/login-history` — Return own recent login history (`HumanSessions.history()`).

## GURU V3 boundary

- `HumanKeys` enforces audience `janaseva-human-api`, isolated from `GURU_API` and `JANA_CALLBACK`.
- GURU V3 has zero access to human signing keys, refresh tokens, `user_sessions`, PostgreSQL, or Redis.
- Human JWTs are never forwarded to AI models or Hugging Face; `backend/src/main` has zero AI/HF/FastAPI dependencies.
