# Step 5 multichannel OTP infrastructure

## Architecture and trust boundary

The reusable OTP engine resides in `com.janaseva.auth.otp` (`OtpService`, `OtpCrypto`, `OtpPolicy`, `RedisOtpStore`, `OtpRateLimiter`, `OtpAuditStore`, `OtpTemplates`, and `OtpDeliveryAdapter` implementations).

- **No direct JWT issuance**: `OtpService.verifyOtp(...)` never issues access or refresh JWTs. It returns a short-lived, single-use, purpose-, identity-, and transaction-bound `OtpVerificationResult` (`audience = "janaseva-otp-internal"`) that future authentication workflows must atomically consume via `OtpService.consumeVerificationResult(...)`.
- **No public OTP endpoints yet**: `Gateway` remains `.anyRequest().denyAll()` (except `GET /actuator/health`) until Step 6+ registration, login, recovery, and MFA workflows are approved.
- **Mock vs live delivery**: Automated tests use `MockOtpDeliveryAdapter` (`jana.otp.mock-enabled=true` in `test`/`dev` only) and `MockRestServiceServer` / mocked `JavaMailSender`. **No real SMS, WhatsApp, or external emails were sent.** `OtpCrypto` and `MockOtpDeliveryAdapter` reject `mock-enabled=true` in `prod`.

## OTP purpose matrix (`OtpPurpose`)

| Purpose | Allowed channels | Grants session auth? | Satisfies MFA? |
|---|---|---|---|
| `REGISTRATION` | `EMAIL`, `SMS`, `WHATSAPP` | Future Step 6+ | No |
| `PASSWORDLESS_LOGIN` | `EMAIL`, `SMS`, `WHATSAPP` | Future Step 6+ | No |
| `EMAIL_VERIFICATION` | `EMAIL` only | No (contact verification only) | No |
| `MOBILE_VERIFICATION` | `SMS`, `WHATSAPP` only | No (contact verification only) | No |
| `PASSWORD_RESET` | `EMAIL`, `SMS`, `WHATSAPP` | No (recovery flow only) | No |
| `MFA_VERIFICATION` | `EMAIL`, `SMS`, `WHATSAPP` | Elevates assurance | Yes |
| `ACCOUNT_ACTIVATION` | `EMAIL`, `SMS`, `WHATSAPP` | Future Step 6+ | No |
| `SENSITIVE_OPERATION_VERIFICATION` | `EMAIL`, `SMS`, `WHATSAPP` | Action approval | Yes |

## Security limits (`OtpPolicy`)

| Parameter | Default | Enforced bounds |
|---|---|---|
| `digits` | `6` | Fixed `6` |
| `ttlSeconds` | `300` (5 min) | `5..600` |
| `maxAttempts` | `5` | `1..10` |
| `resendCooldownSeconds` | `60` | `1..300` |
| `maxSendsPerHour` | `5` | `1..20` |
| `maxVerifyPerHour` | `15` | `3..50` |
| `receiptTtlSeconds` | `120` (2 min) | `5..300` |
| `globalChannelBudgetPerHour` | `10000` | `10..1000000` |

## Generation and Redis HMAC storage

- **Generation (`OtpCrypto.generateSixDigitOtp`)**: `java.security.SecureRandom.nextInt(1_000_000)` formatted with `%06d` (preserves leading zeroes). No `java.util.Random`, timestamp derivation, or fixed/master OTP.
- **Keyed digest**: `HMAC-SHA256(JANA_OTP_HMAC_SECRET, challengeId + "|" + purpose + "|" + channel + "|" + normalizedDestination + "|" + otp)`. Production requires `JANA_OTP_HMAC_SECRET` (>= 32 chars), separate from JWT signing keys.
- **Redis storage (`RedisOtpStore`)**:
  - `otp:challenge:{challengeId}` (Hash, TTL = `ttlSeconds`): stores HMAC digest, metadata, `attempts`, and `status` (`PENDING`, `VERIFIED`, `EXPIRED`, `LOCKED`, `REPLACED`).
  - `otp:active:{purpose}:{channel}:{destHash}`: tracks active challenge so a resend atomically marks the prior `PENDING` challenge `REPLACED`.
  - `otp:receipt:{receiptId}`: short-lived single-use verification receipt consumed atomically via Lua `CONSUME_RECEIPT` (`GET` + scope check + `DEL`).
  - **Fail-closed**: Any Redis failure throws `OtpDomain.OtpException` (`OTP_STORAGE_UNAVAILABLE` / `OTP_RATE_LIMIT_UNAVAILABLE`) with no in-memory fallback.

## Delivery adapters and failure handling

- **Email (`EmailOtpAdapter`)**: Uses `JavaMailSender`, `Identifiers.email()` normalization, CRLF/`%0a`/`%0d` header-injection rejection, multilingual templates (`EN`, `MR`, `HI` via `OtpTemplates`), and mandatory STARTTLS/SSL for non-localhost SMTP hosts.
- **SMS (`SmsOtpAdapter`)**: `Identifiers.mobile()` E.164 normalization (`+91[6-9][0-9]{9}` for Indian numbers), HTTPS-only endpoint validated against `jana.otp.sms.trusted-hosts`, bounded timeouts, `Idempotency-Key`, DLT `templateId` payload.
- **WhatsApp (`WhatsAppOtpAdapter`)**: Official WhatsApp Business API `AUTHENTICATION` template payload, HTTPS-only trusted-host validation, bounded timeouts, `Idempotency-Key`. Never uses unofficial WhatsApp Web automation.
- **Failure classification**: `4xx` -> `REJECTED` (no retry); `5xx` -> 1 controlled retry with same `Idempotency-Key` -> `RETRYABLE_FAILURE`; I/O timeout -> `RETRYABLE_FAILURE` (never blindly retried to prevent duplicate sends).

## Rate limiting and abuse prevention (`OtpRateLimiter`)

Atomic Lua scripts enforce:
- Per-`(purpose, channel, destination)` resend cooldown (`60s`).
- Cross-channel and cross-purpose hourly destination limit (`5/hr`).
- Cross-channel and cross-purpose hourly account limit (`5/hr`).
- Hourly client IP limit (`20/hr`) using `OtpCrypto.resolveClientIp`, which ignores `X-Forwarded-For` unless `remoteIp` is in `jana.otp.trusted-proxies`.
- Global hourly channel budget (`10000/hr`).
- Aggregate hourly verification attempt limit (`15/hr`) across repeated challenge creations.
- `OtpDomain.OtpRiskEvaluator` hook interface ready for future CAPTCHA/risk integration.

## PostgreSQL audit integration (`V7__otp_audit.sql`)

`foundation.otp_audit_events` stores `challenge_id`, `user_id`, `transaction_id`, `channel`, `purpose`, `masked_destination` (e.g., `c***@example.org`, `+91******3210`), `event_type`, `delivery_status`, `failure_reason`, `provider_message_id`, `correlation_id`, and `occurred_at`. `municipal_app` has `SELECT, INSERT` only (append-only; no `UPDATE` or `DELETE`).

## Future integration contracts

1. **Citizen registration / Passwordless login**: Call `requestOtp` -> user submits OTP -> `verifyOtp` -> `consumeVerificationResult` inside the login/registration transaction before calling `HumanSessions.open(...)`.
2. **Password recovery**: Call `requestOtp(PASSWORD_RESET)` -> `verifyOtp` -> `consumeVerificationResult` inside credential-update transaction (incrementing `credential_version`).
3. **MFA**: Require `OtpPurpose.MFA_VERIFICATION.satisfiesMfa()` (`true`) before elevating `Actor.Assurance` to `MFA`.

## Live provider activation requirements (deferred)

- **Production environment variables**: `JANA_OTP_HMAC_SECRET` (>=32 chars), `jana.otp.mock-enabled=false`.
- **Email**: SMTP host/port/credentials with TLS (`STARTTLS` or `SSL`).
- **SMS (India)**: Registered DLT Principal Entity ID, approved DLT Sender ID, approved DLT `templateId`, HTTPS gateway endpoint in `trusted-hosts`, and API key.
- **WhatsApp**: Meta WhatsApp Business Account, approved `AUTHENTICATION` template (`janaseva_auth_otp`), Graph API endpoint in `trusted-hosts`, and system-user access token.
