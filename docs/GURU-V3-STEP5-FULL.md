# JANA SEVA 3.0 — GURU V3

# STEP 5 — SECURE MULTICHANNEL OTP INFRASTRUCTURE

## DEVELOPER APPROVAL AND PRECONDITIONS

Step 4 has been reported COMPLETE AND VERIFIED.

Before formally accepting Step 4, inspect its actual Java implementation, database migrations, security configuration and automated test reports.

The latest review shows documentation changes only. Confirm that the underlying implementation already exists and was genuinely verified.

Do not proceed if Step 4 consists only of documentation or if mandatory verification evidence is missing.

Once the baseline is verified, record Step 4 approval and implement Step 5 only.

## 1. PROJECT CONTEXT

- Workspace: C:\Projects\GURU
- Repository: vidhit79/jana-seva
- Branch: feature/authentication-layer
- Milestone: 5 of 16
- Java 21
- Existing verified Spring Boot 4.x version
- Spring Security
- PostgreSQL 17
- Redis 7
- Flyway
- Docker and Docker Compose
- Maven
- Testcontainers

Preserve all existing verified implementations and uncommitted changes.

Do not access the previous G: drive.

Read all previous master specifications, verification reports, architecture decisions, identity documentation, session documentation, GURU V3 governance and Hugging Face governance documentation.

Save this complete specification as:

docs/GURU-V3-STEP5-FULL.md

Verify that it contains all stages A–M.

## 2. OBJECTIVE

Implement secure, reusable OTP infrastructure supporting:

- Email OTP.
- SMS OTP.
- WhatsApp OTP.
- Cryptographically secure generation.
- Protected temporary storage.
- Single-use verification.
- Expiration.
- Resend cooldown.
- Distributed rate limiting.
- Brute-force protection.
- Replay protection.
- Provider-independent delivery.
- Delivery failure handling.
- Authentication purpose isolation.
- Structured security events.
- Future citizen login integration.
- Future password recovery integration.
- Future MFA integration.

Do not implement complete registration, login, password recovery or MFA workflows in this milestone.

## 3. GLOBAL EXECUTION RULES

For every stage:

1. Inspect existing implementation.
2. Identify requirements.
3. Plan necessary changes.
4. Implement missing functionality.
5. Compile.
6. Execute positive tests.
7. Execute negative tests.
8. Review security.
9. Fix failures.
10. Rerun verification.
11. Execute relevant regression tests.
12. Record actual commands, exit codes and evidence.

Use PASS, FAIL, BLOCKED or NOT APPLICABLE.

Explain every NOT APPLICABLE result.

Do not fabricate evidence.

Do not weaken security to pass tests.

Do not skip failing tests.

Do not modify frontend or AI team files.

Do not commit, push, merge or deploy.

Use synthetic test identities and destinations only.

Do not send real OTP messages without explicit developer approval.

## STAGE A — BASELINE VERIFICATION

Inspect:

- Current workspace and Git branch.
- Existing uncommitted changes.
- Step 1–4 master specifications.
- Step 1–4 verification reports.
- Actual JWT and session implementation.
- Identity schema.
- RBAC and ABAC services.
- Existing OTP-related tables and services.
- Redis configuration.
- PostgreSQL configuration.
- Flyway migration history.
- Docker infrastructure.

Verify that Step 4 contains functional implementations, not documentation alone.

Confirm that existing production JWT configuration fails securely when required signing keys are missing.

Preserve JANA_PROD_KEYS and JANA_JWT_ISSUER configuration requirements.

### CHECKPOINT A

Verify:

- Correct workspace and branch.
- Docker operational.
- PostgreSQL 17 operational.
- Redis 7 operational.
- Flyway validation passes.
- Hibernate schema validation passes.
- Actual JWT issuance and validation tests pass.
- Refresh token rotation tests pass.
- Session revocation tests pass.
- Complete Step 1–4 regression suite passes.

Record actual test counts and exit codes.

Stop if mandatory baseline verification fails.

## STAGE B — OTP DOMAIN AND PURPOSE ISOLATION

Implement a centralized OTP challenge model.

Supported channels:

- EMAIL
- SMS
- WHATSAPP

Supported purposes:

- REGISTRATION
- PASSWORDLESS_LOGIN
- EMAIL_VERIFICATION
- MOBILE_VERIFICATION
- PASSWORD_RESET
- MFA_VERIFICATION
- ACCOUNT_ACTIVATION
- SENSITIVE_OPERATION_VERIFICATION

Inspect existing enums and identity models before creating new ones.

Each challenge must be bound to:

- Unique challenge identifier.
- Intended identity or registration transaction.
- Normalized destination.
- Delivery channel.
- Authentication purpose.
- Relevant authentication transaction.
- Creation timestamp.
- Expiration timestamp.
- Verification attempt count.
- Challenge status.

An OTP issued for one purpose must never authorize another purpose.

An OTP issued to one account must never authenticate another account.

Successful OTP verification must return a restricted, single-use verification result bound to its original purpose.

Do not directly issue JWTs from the generic OTP verification service.

### CHECKPOINT B

Verify:

- Valid challenge creation.
- Invalid purpose rejection.
- Invalid channel rejection.
- Cross-purpose misuse rejection.
- Cross-account misuse rejection.
- Cross-channel misuse rejection.
- Challenge identifier manipulation rejection.
- Verification result scope enforcement.

## STAGE C — SECURE OTP GENERATION

Implement OTP generation using Java SecureRandom or an equivalent cryptographically secure mechanism.

Proposed policy:

- Six numeric digits.
- Five-minute validity.
- Maximum five verification attempts.
- Sixty-second resend cooldown.
- Maximum five send requests per hour per destination.

Make security limits centrally configurable within safe bounds.

Requirements:

- Preserve leading zeroes.
- Uniform random generation.
- No predictable sequences.
- No timestamp-derived OTPs.
- No java.util.Random.
- No fixed production OTP.
- No master OTP.
- No development bypass in production.

Never return the OTP in a public API response.

### CHECKPOINT C

Verify:

- Correct OTP format.
- Leading zero preservation.
- Secure generator implementation.
- Valid configuration.
- Invalid configuration rejection.
- No fixed OTP bypass.
- No OTP disclosure in API responses.

Do not claim cryptographic security solely from statistical randomness tests.

## STAGE D — SECURE REDIS STORAGE

Use Redis 7 for temporary OTP challenge storage.

Store a keyed cryptographic digest of the OTP using HMAC-SHA-256 or an equivalent approved mechanism.

Bind the digest to the challenge identifier, purpose, channel and destination.

Do not use plain SHA-256 alone for six-digit OTP storage.

The HMAC secret must be separate from JWT signing keys and supplied through protected configuration.

Requirements:

- Five-minute challenge expiry.
- Atomic verification.
- Atomic attempt counting.
- Atomic single-use consumption.
- Secure comparison.
- Previous challenge invalidation on successful resend replacement.
- No plaintext OTP persistence.
- No plaintext OTP in PostgreSQL.
- No raw OTP in Redis.
- No OTP exposure through Redis key names.

Use an appropriate atomic Redis operation or Lua script.

Maintain replay protection for verification results.

Redis outages must fail securely.

Do not fall back to an insecure in-memory production OTP store.

### CHECKPOINT D

Verify:

- Challenge storage.
- Expiration.
- Digest protection.
- Correct OTP verification.
- Incorrect OTP rejection.
- Maximum attempt enforcement.
- Single-use consumption.
- Replay rejection.
- Concurrent verification safety.
- Redis restart behavior.
- Redis outage behavior.
- No plaintext OTP storage.

## STAGE E — OTP DELIVERY PROVIDER ARCHITECTURE

Implement provider-independent delivery interfaces.

Support adapters for:

- Email SMTP or approved email API.
- SMS delivery provider.
- WhatsApp Business authentication messaging provider.

Separate OTP generation from delivery.

Use explicit provider configuration and dependency injection.

Support:

- Delivery request identifier.
- Provider message identifier.
- Delivery status.
- Bounded timeouts.
- Controlled retries.
- Failure classification.
- Provider rate limits.
- Idempotency where supported.
- Sanitized provider error handling.

Do not blindly retry ambiguous delivery failures.

Do not automatically switch to a different destination or channel without user authorization.

Create mock delivery providers for automated testing.

Ensure mock providers cannot activate in production.

Do not provision paid services.

Do not send real messages.

### CHECKPOINT E

Verify:

- Provider interface contracts.
- Mock email delivery.
- Mock SMS delivery.
- Mock WhatsApp delivery.
- Timeout handling.
- Provider failure handling.
- Retry safety.
- Duplicate delivery prevention where supported.
- Production mock-provider rejection.
- No provider credentials in source code.

## STAGE F — EMAIL OTP INFRASTRUCTURE

Implement the email delivery adapter using supported Spring Boot mail functionality or a suitable provider interface.

Support:

- Email address normalization.
- Email syntax validation.
- Configurable sender.
- English, Marathi and Hindi message templates.
- OTP expiry information.
- Purpose-specific messaging.
- Safe template rendering.
- SMTP authentication configuration.
- TLS requirements for external SMTP.

Use Mailpit or an equivalent isolated local email-testing service where appropriate.

Bind local testing interfaces to localhost.

Do not expose local email-testing interfaces publicly.

Do not use a personal Gmail password.

Do not require real email credentials for automated tests.

CHECKPOINT F

Verify:

- Local email delivery.
- Correct recipient.
- Correct OTP template.
- Multilingual template rendering.
- Invalid destination rejection.
- Header injection prevention.
- SMTP failure handling.
- No real email sent.
- No credentials committed.

## STAGE G — SMS AND WHATSAPP INFRASTRUCTURE

Implement separate SMS and WhatsApp delivery adapters.

Use configurable provider interfaces.

Requirements:

- E.164 phone number normalization.
- Indian mobile number compatibility.
- Support for approved authentication templates.
- Provider-specific request validation.
- Secure HTTPS transport.
- Provider credential isolation.
- Delivery status handling.
- Configurable provider endpoints restricted to trusted hosts.
- Appropriate provider timeouts.
- No unrestricted user-controlled message content.

For WhatsApp:

- Use approved authentication message templates.
- Prepare compatibility with official WhatsApp Business messaging.
- Do not use unofficial WhatsApp Web automation.
- Do not automate personal WhatsApp accounts.

For SMS:

- Document applicable Indian DLT registration and template requirements.
- Do not assume free public SMS delivery.

Use mocked HTTP provider responses for verification.

Do not activate live delivery.

### CHECKPOINT G

Verify:

- Valid Indian mobile normalization.
- Valid international number normalization.
- Invalid number rejection.
- SMS provider request construction.
- WhatsApp authentication template construction.
- Mock successful delivery.
- Mock provider rejection.
- Timeout handling.
- Credential redaction.
- No real messages sent.

## STAGE H — RATE LIMITING AND ABUSE PREVENTION

Implement distributed Redis-based rate limiting.

Apply limits using appropriate combinations of:

- Destination.
- Account.
- IP address.
- Challenge identifier.
- Authentication purpose.
- Delivery channel.
- Global provider budget.

Enforce:

- Sixty-second resend cooldown.
- Five send requests per hour per destination.
- Maximum five verification attempts per challenge.
- Additional aggregate verification limits to prevent bypass through repeated challenge creation.
- Atomic counter updates.
- Counter expiry.
- Concurrent request protection.

Do not allow switching channels or purposes to bypass aggregate destination or account limits.

Do not trust arbitrary X-Forwarded-For headers.

Use trusted proxy configuration.

Prevent:

- OTP bombing.
- OTP brute-force attacks.
- Account enumeration.
- SMS pumping.
- WhatsApp messaging abuse.
- Distributed resend abuse.
- Provider cost exhaustion.

Return appropriate sanitized responses.

Prepare future CAPTCHA and risk-based verification hooks.

### CHECKPOINT H

Verify:

- Normal request allowance.
- Resend cooldown enforcement.
- Hourly destination limit.
- Account-level limits.
- Cross-channel limit enforcement.
- Concurrent rate limiting.
- Verification attempt exhaustion.
- Spoofed proxy header rejection.
- Redis failure handling.
- Generic responses for account existence.
- Provider budget protection.

## STAGE I — OTP VERIFICATION AND AUTHENTICATION CONTRACTS

Implement reusable OTP verification services.

Verification must validate:

- Challenge identifier.
- Challenge status.
- Expiration.
- Intended identity.
- Destination.
- Channel.
- Purpose.
- Authentication transaction.
- Remaining attempts.
- OTP digest.

A successful verification must atomically consume the challenge.

Return a restricted verification result that is:

- Short-lived.
- Single-use.
- Purpose-bound.
- Identity-bound.
- Transaction-bound.
- Audience-restricted.

Prepare integration contracts for:

- Citizen registration.
- Passwordless citizen login.
- Email verification.
- Mobile verification.
- Password recovery.
- MFA verification.
- Account activation.
- Sensitive operations.

Do not treat contact verification as full authentication.

Do not allow OTP verification alone to bypass privileged MFA.

Do not expose unrestricted public OTP endpoints before their complete authentication context can be enforced.

### CHECKPOINT I

Verify:

- Successful verification.
- Incorrect OTP rejection.
- Expired OTP rejection.
- Consumed OTP rejection.
- Cross-purpose rejection.
- Cross-account rejection.
- Concurrent verification.
- Verification result replay rejection.
- No unauthorized JWT issuance.
- No privileged MFA bypass.

## STAGE J — DATABASE AND AUDIT INTEGRATION

Inspect existing security event and identity schemas.

Reuse existing tables wherever appropriate.

Create additional Flyway migrations only when necessary.

PostgreSQL may store:

- OTP request event reference.
- Identity reference where available.
- Channel.
- Purpose.
- Masked destination.
- Delivery status.
- Verification outcome.
- Timestamp.
- Failure reason code.
- Correlation ID.
- Provider message reference where necessary.

Do not persist OTP plaintext.

Do not persist raw verification secrets.

Do not expose full destinations in general audit logs.

Apply retention and access-control foundations.

Preserve existing migration checksums.

### CHECKPOINT J

Verify:

- Audit event persistence.
- Masked destination handling.
- Valid event relationships.
- Sensitive data exclusion.
- Migration compatibility.
- Transaction failure handling.
- Audit access restrictions.
- Existing identity schema preservation.

## STAGE K — GURU V3 ISOLATION AND SECURITY AUDIT

GURU V3 must never have access to:

- OTP generation secrets.
- OTP values.
- OTP digests.
- Verification results.
- OTP delivery credentials.
- Email provider credentials.
- SMS provider credentials.
- WhatsApp provider credentials.
- Human authentication Redis data.
- Human authentication database records.

Do not forward OTPs to FastAPI, Qwen, OCR, ASR, RAG or Hugging Face.

Human OTP verification must remain independent of AI model availability.

Preserve both Pipeline A and Pipeline B authorization boundaries.

Review:

- OTP prediction.
- OTP replay.
- OTP brute force.
- Race conditions.
- Cross-purpose misuse.
- Account enumeration.
- Destination manipulation.
- Provider credential leakage.
- SSRF.
- Log leakage.
- Delivery abuse.
- Rate limit bypass.
- Redis fail-open behavior.
- Privilege escalation.
- Production mock-provider activation.

Execute available dependency and secret scans.

### CHECKPOINT K

Verify:

- GURU cannot access OTP services without explicitly authorized human authentication boundaries.
- No GURU scope grants OTP credential access.
- No AI dependencies introduced.
- No Hugging Face credentials required.
- No sensitive authentication data exported.
- Confirmed critical and high-severity Step 5 findings resolved.

## STAGE L — COMPLETE AUTOMATED VERIFICATION

Execute:

.\mvnw.cmd clean verify

Use the appropriate backend working directory.

Run:

- OTP generation unit tests.
- OTP domain tests.
- OTP storage tests.
- Expiration tests.
- Attempt limit tests.
- Resend tests.
- Replay protection tests.
- Email delivery tests.
- SMS mock-provider tests.
- WhatsApp mock-provider tests.
- Provider timeout tests.
- Provider failure tests.
- Redis integration tests.
- PostgreSQL integration tests.
- Concurrent verification tests.
- Concurrent resend tests.
- Rate limit bypass tests.
- Account enumeration tests.
- Cross-purpose isolation tests.
- Production configuration tests.
- GURU isolation tests.
- Complete Step 1–4 regression suite.

Use real PostgreSQL 17 and Redis 7 Testcontainers where appropriate.

Use controlled clocks and configurable short test TTLs.

Do not wait five real minutes for every expiration test.

Inspect Surefire and Failsafe reports.

### CHECKPOINT L

Report:

- Unit test count.
- Integration test count.
- Passed tests.
- Failed tests.
- Errors.
- Skipped tests.
- Line coverage.
- Branch coverage.
- Concurrency results.
- Provider simulation results.
- Testcontainers results.
- Build duration.
- Actual exit code.

Fix failures and rerun the complete suite.

## STAGE M — DOCUMENTATION AND FINAL ACCEPTANCE

Create or update:

- docs/GURU-V3-STEP5-FULL.md
- docs/step-5-verification.md
- OTP architecture documentation.
- OTP purpose matrix.
- OTP challenge lifecycle documentation.
- Redis storage design.
- Email delivery documentation.
- SMS provider integration documentation.
- WhatsApp provider integration documentation.
- Rate limiting documentation.
- Provider failure handling documentation.
- Environment configuration documentation.
- Future citizen login integration contracts.
- Future password recovery integration contracts.
- Future MFA integration contracts.

Document:

- Actual implemented functionality.
- OTP security limits.
- Challenge lifecycle.
- Storage design.
- Provider interfaces.
- Mock and live delivery distinctions.
- Required future credentials.
- Provider-specific activation requirements.
- Production restrictions.
- Known limitations.
- Deferred functionality.

Review the complete Git diff.

Verify that frontend and AI team files remain unchanged.

Verify no commits, pushes, merges or deployments occurred.

Verify that existing PostgreSQL and Redis volumes and protected backups remain preserved.

## FINAL ACCEPTANCE CRITERIA

Step 5 can be marked COMPLETE AND VERIFIED only when:

- Step 1–4 implementations remain operational.
- All mandatory Stage A–M checkpoints pass.
- Secure OTP generation works.
- Keyed OTP digest storage works.
- Five-minute expiration works.
- Maximum attempt enforcement works.
- Resend cooldown works.
- Distributed rate limiting works.
- Single-use verification works.
- Replay protection works.
- Concurrent verification is safe.
- Email delivery is verified locally.
- SMS and WhatsApp adapters pass simulated provider tests.
- Provider failures are handled securely.
- Redis failure does not bypass security.
- OTP purposes remain isolated.
- Privileged MFA cannot be bypassed.
- No plaintext OTPs are persisted.
- GURU remains isolated.
- Complete regression suite passes.
- No mandatory tests are unexpectedly skipped.
- No unresolved critical or high-severity Step 5 findings remain.
- Documentation distinguishes simulated delivery from actual public delivery.

Do not claim real SMS or WhatsApp delivery has been verified unless real authorized provider testing occurred.

## FINAL REPORT FORMAT

Provide:

1. Executive summary.
2. Workspace and branch.
3. Step 4 baseline evidence.
4. Created and modified files.
5. OTP architecture.
6. Challenge lifecycle.
7. OTP generation security.
8. Redis storage design.
9. Email delivery verification.
10. SMS adapter verification.
11. WhatsApp adapter verification.
12. Rate limiting verification.
13. Replay protection verification.
14. Concurrent verification results.
15. Purpose isolation results.
16. Provider failure handling.
17. PostgreSQL audit integration.
18. GURU V3 isolation.
19. Positive test results.
20. Negative test results.
21. Complete automated test statistics.
22. Code coverage.
23. Security audit findings.
24. Stage A–M checkpoint table.
25. Commands executed and exit codes.
26. Architectural decisions.
27. Deviations and limitations.
28. Remaining blockers.
29. Manual developer actions required.
30. Future live provider requirements.
31. Final milestone verdict.

Use exactly one final verdict:

COMPLETE AND VERIFIED

INCOMPLETE

BLOCKED

## STRICT SCOPE RESTRICTIONS

Do not implement:

- Complete citizen registration.
- Complete passwordless login.
- Production password login.
- Officer login.
- Administrator login.
- Google OAuth.
- Complete password recovery.
- Complete MFA enrollment.
- Guest authentication workflows.
- GURU machine token issuance.
- Complaint business logic.
- Complaint queues.
- Document application workflows.
- OCR.
- ASR.
- RAG.
- AI training.
- Hugging Face integration.
- Frontend modifications.
- Paid service provisioning.
- Public deployment.

Complete Step 5 only.

Do not begin Step 6 without explicit developer approval.
