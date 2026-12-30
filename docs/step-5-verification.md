# Step 5 · Secure multichannel OTP infrastructure

**COMPLETE AND VERIFIED** for the internal multichannel OTP infrastructure.

[Specification](GURU-V3-STEP5-FULL.md) · [OTP architecture, limits, adapters and contracts](otp.md)

`C:\Projects\GURU`, `vidhit79/jana-seva`, `feature/authentication-layer`. Step 4 baseline (`V6__human_sessions.sql`, `HumanKeys`, `HumanSessions`, `HumanBearer`, `BrowserTokens`, `RefreshLimit`, `SessionSecurity`, `Gateway`, `HumanKeysTest`, `SessionIT`) inspected and verified operational before starting Step 5. No branch switch, commit, push, merge, deployment, frontend, AI team, or Step 6 work. All 13 stage headings (A–M) are verified in [GURU-V3-STEP5-FULL.md](GURU-V3-STEP5-FULL.md).

## Checkpoints

| Stage | Status | Verification |
|---|---|---|
| A | PASS | Verified Step 4 Java classes, `V6__human_sessions.sql`, `Gateway`, `HumanKeysTest` (5/5), `SessionIT` (12/12), healthy Docker Postgres 17 & Redis 7, and Step 1–4 regression suite. |
| B | PASS | `OtpChannel`, `OtpPurpose`, `OtpChallengeStatus`, `OtpDomain`, and `OtpService` enforce channel/purpose binding, cross-purpose/cross-account/cross-channel/transaction isolation, and no direct JWT issuance (`OtpIT.migrationAuditAndLifecycle`, `OtpUnitTest.policyBoundsAndPurposeIsolation`). |
| C | PASS | `OtpCrypto.generateSixDigitOtp()` uses `SecureRandom` with `%06d` leading-zero preservation; `OtpPolicy` validates safe bounds; production rejects missing/short `JANA_OTP_HMAC_SECRET` and `mock-enabled=true` (`OtpUnitTest.cryptoGenerationHmacMaskingAndProxy`). |
| D | PASS | `RedisOtpStore` stores keyed HMAC-SHA-256 digests (`challengeId|purpose|channel|destination|otp`), atomic Lua `VERIFY_CHALLENGE` and `CONSUME_RECEIPT`, resend replacement (`REPLACED`), 5-minute TTL, replay rejection, and fail-closed Redis outage (`OtpIT.expirationAttemptLockoutAndResendReplacement`, `redisOutageFailsClosed`). |
| E | PASS | `OtpDeliveryAdapter` separates generation from delivery with `requestId`, `providerMessageId`, `DeliveryStatus`, bounded timeouts, `Idempotency-Key`, controlled retry on `5xx`, no retry on `4xx`/timeout, and `MockOtpDeliveryAdapter` rejecting `prod` (`OtpUnitTest.smsAndWhatsAppAdapters`). |
| F | PASS | `EmailOtpAdapter` + `OtpTemplates` verify `EN`/`MR`/`HI` templates, `Identifiers.email()` normalization, CRLF/`%0a`/`%0d` header-injection rejection, mandatory TLS for non-localhost SMTP, and `MailSendException` -> `RETRYABLE_FAILURE` (`OtpUnitTest.templatesAndEmailAdapter`). |
| G | PASS | `SmsOtpAdapter` + `WhatsAppOtpAdapter` verify E.164/`+91` normalization, HTTPS-only trusted-host enforcement, DLT & WhatsApp `AUTHENTICATION` template payloads, `MockRestServiceServer` 200/400/500 responses, and credential redaction. No real SMS/WhatsApp sent. |
| H | PASS | `OtpRateLimiter` enforces resend cooldown, cross-channel/cross-purpose hourly destination & account limits, IP limit with `OtpCrypto.resolveClientIp` rejecting spoofed `X-Forwarded-For`, global budget, aggregate verify limit, and fail-closed Redis outage (`OtpIT.rateLimitingCrossChannelAndConcurrency`). |
| I | PASS | `OtpService.verifyOtp` and `consumeVerificationResult` return and atomically consume short-lived, single-use, purpose/identity/transaction-bound `OtpVerificationResult` (`audience="janaseva-otp-internal"`), rejecting replay and privileged MFA bypass. |
| J | PASS | `V7__otp_audit.sql` creates `foundation.otp_audit_events` with masked destinations, correlation IDs, append-only `SELECT, INSERT` grants for `municipal_app`, zero plaintext/digest columns, and safe handling of bogus `userId` (`OtpIT.migrationAuditAndLifecycle`). |
| K | PASS | `CapturedOutput` confirms no OTP plaintext in logs; `git grep` confirms zero AI/HF/FastAPI references in `backend/src/main`; OSV (175 deps, 0 hits) and Gitleaks (`backend/src`, 0 leaks) pass. |
| L | PASS | `.\mvnw.cmd -B -ntp clean verify` exited 0 in 1m18s: 88/88 tests passed (20 Surefire unit + 68 Failsafe integration), 0 failures, 0 errors, 0 skipped. JaCoCo: 978/1072 lines (91.23%), 502/687 branches (73.07%). |
| M | PASS | Saved `docs/GURU-V3-STEP5-FULL.md`, created `docs/otp.md` and `docs/step-5-verification.md`, verified `git status` and healthy Docker containers, with no frontend/AI modifications or commits/pushes. |

## Commands and test statistics

- `.\mvnw.cmd -B -ntp clean verify` (from `backend/`): **exit 0** (01:18 min).
  - **Surefire (20)**: `IdentifiersTest` 3, `OtpUnitTest` 4, `HumanKeysTest` 5, `PipelinePolicyTest` 3, `CompatibilityTest` 2, `EnvironmentGuardTest` 2, `ErrorsTest` 1.
  - **Failsafe (68)**: `FoundationIT` 26, `IdentityIT` 13, `OtpIT` 4, `AuthorizationIT` 13, `SessionIT` 12.
  - **Total**: 88 discovered, 88 executed, 88 passed, 0 failed, 0 errors, 0 skipped.
  - **JaCoCo XML**: 978/1072 lines (**91.23%**), 502/687 branches (**73.07%**), 225/236 methods (**95.34%**), 89/91 classes (**97.80%**).
- OSV dependency batch query (`backend/target/tree.txt`, 175 Maven coordinates): **0 vulnerabilities**.
- Gitleaks (`zricethezav/gitleaks:latest`, `--network none`) on `backend/src` (255.80 KB): **exit 0** (0 leaks).
- `git grep --no-index -ilE "huggingface|hf_token|fastapi|inference" -- backend/src/main`: **exit 1** (0 matches).

## Change inventory

- **Added**:
  - `docs/GURU-V3-STEP5-FULL.md`, `docs/otp.md`, `docs/step-5-verification.md`
  - `backend/src/main/resources/db/migration/V7__otp_audit.sql`
  - `backend/src/main/java/com/janaseva/auth/otp/{OtpChannel,OtpPurpose,OtpChallengeStatus,OtpLanguage,OtpPolicy,OtpDomain,OtpCrypto,RedisOtpStore,OtpRateLimiter,OtpDeliveryAdapter,OtpTemplates,EmailOtpAdapter,SmsOtpAdapter,WhatsAppOtpAdapter,MockOtpDeliveryAdapter,OtpAuditStore,OtpService}.java`
  - `backend/src/test/java/com/janaseva/auth/otp/{OtpUnitTest,OtpIT}.java`
- **Modified**:
  - `backend/pom.xml` (added `spring-boot-starter-mail`)
  - `backend/src/main/java/com/janaseva/auth/identity/Identifiers.java` (made `Identifiers`, `email`, `mobile` `public` for reuse)
  - `backend/src/test/java/com/janaseva/{FoundationIT,auth/identity/IdentityIT,auth/rbac/SessionIT}.java` (updated Flyway migration/table count expectations from V6/27 to V7/28)
