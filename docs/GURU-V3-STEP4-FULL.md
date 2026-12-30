# JANA SEVA 3.0 — GURU V3
# STEP 4 — JWT AND SESSION MANAGEMENT

## DEVELOPER APPROVAL

Step 3 — Core Authorization and RBAC is approved based on the reported completion.

You are authorised to implement Step 4 only.

## 1. PROJECT CONTEXT

- Workspace: C:\Projects\GURU
- Repository: vidhit79/jana-seva
- Branch: feature/authentication-layer
- Milestone: 4 of 16
- Java 21
- Existing verified Spring Boot 4.x version
- Spring Security
- PostgreSQL 17
- Redis 7
- Flyway
- Docker and Docker Compose
- Maven
- Testcontainers

Preserve all verified Step 1–3 implementations and existing uncommitted changes.

Read the existing master specifications, verification reports, architecture decisions, identity schema, RBAC policies, GURU V3 governance and Hugging Face governance documents.

Save this complete specification as:

docs/GURU-V3-STEP4-FULL.md

Verify that the saved specification contains all stages A–M.

Do not access the previous G: drive.

## 2. OBJECTIVE

Implement a production-oriented human JWT and session management foundation supporting:

- RS256 access JWTs.
- Secure opaque refresh tokens.
- Refresh token rotation.
- Refresh token reuse detection.
- Independent device sessions.
- Unlimited simultaneous sessions.
- Unlimited maximum active session duration.
- Fifteen-minute inactivity timeout.
- Remember-me compatibility.
- Automatic refresh compatibility.
- Immediate session revocation.
- Individual session logout.
- Logout from all sessions.
- Signing key rotation.
- Current account status enforcement.
- Current RBAC and ABAC enforcement.
- Secure browser token transport.
- Session security events.
- Future password, OTP, OAuth and MFA integration.

Do not implement citizen registration, password verification, OTP delivery, Google OAuth or MFA enrollment.

Production session creation must not be accessible without a trusted, successfully verified authentication result.

Use test-only authentication fixtures for session issuance verification.

## 3. GLOBAL EXECUTION RULES

For every stage:

1. Inspect existing implementation.
2. Identify dependencies and requirements.
3. Plan necessary changes.
4. Implement.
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

Do not weaken security or disable tests.

Do not introduce production authentication bypasses.

Do not modify frontend or AI team files.

Do not commit, push, merge or deploy.

Use synthetic test identities only.

## STAGE A — BASELINE VERIFICATION

Inspect:

- Current workspace and branch.
- Existing uncommitted changes.
- Step 1–3 verification reports.
- Spring Security configuration.
- Identity repositories.
- RBAC and ABAC services.
- Existing security event structures.
- Flyway migration history.
- Docker infrastructure.
- PostgreSQL and Redis configuration.

Determine the next valid migration version.

Do not assume the existing database schema is empty.

Do not modify applied migrations V1–V4 or any other applied migrations.

### CHECKPOINT A

Verify:

- Correct workspace and branch.
- Existing implementations preserved.
- PostgreSQL 17 operational.
- Redis 7 operational.
- Docker operational.
- Flyway validation passes.
- Hibernate schema validation passes.
- Complete Step 1–3 regression suite passes.

Record actual baseline test counts.

Stop if mandatory baseline verification fails.

## STAGE B — SESSION DATABASE FOUNDATION

Implement or extend:

- user_sessions
- refresh_tokens
- token_families
- trusted_devices
- login_history
- security_events
- signing_key_metadata

Inspect existing schema and avoid duplicate tables.

Session records should support:

- Session UUID.
- Human identity UUID.
- Session status.
- Creation timestamp.
- Last meaningful activity timestamp.
- Last refresh timestamp.
- Revocation timestamp.
- Revocation reason.
- Device identifier.
- Sanitized device description.
- Remember-me preference.
- Authentication method.
- Authentication assurance.
- Credential version.
- Authentication timestamp.

Support multiple independent sessions per account.

Do not impose a maximum simultaneous session count.

Do not impose an absolute maximum duration on continuously active sessions.

Enforce fifteen-minute inactivity expiration.

Use PostgreSQL as the authoritative source for session and revocation state.

Store refresh token digests only.

Use appropriate foreign keys, unique constraints, indexes and transactional protections.

Do not store raw access tokens, raw refresh tokens or private signing keys in session records.

### CHECKPOINT B

Verify:

- Fresh database migration.
- Upgrade from Step 3 schema.
- Applied migration checksum preservation.
- Session ownership constraints.
- Refresh token digest uniqueness.
- Token family relationships.
- Valid session states.
- Invalid foreign key rejection.
- Multiple device sessions.
- Transaction rollback.
- Concurrent session creation.
- No plaintext token storage.

## STAGE C — JWT SIGNING KEY MANAGEMENT

Implement RS256 signing using supported Spring Security and JOSE libraries.

Requirements:

- RSA keys of at least 2048 bits.
- Explicit algorithm allowlist.
- Unique key identifiers using kid.
- Active signing key.
- Trusted verification key registry.
- Signing key rotation compatibility.
- Previous verification key retention for valid outstanding tokens.
- Emergency signing key retirement.
- Persistent key configuration across application restarts.

Production keys must be supplied through protected environment configuration, mounted secrets or another approved secret-management mechanism.

Do not generate a new production signing key on every startup.

Development and test keys must be isolated from production keys.

Never commit private keys.

Do not log key material.

Fail securely if required production signing configuration is missing or invalid.

Do not retrieve verification keys from arbitrary token-controlled URLs.

### CHECKPOINT C

Verify:

- Valid signing key configuration.
- Invalid key rejection.
- Missing production key rejection.
- Signing and verification.
- Unknown kid rejection.
- Algorithm substitution rejection.
- Unsigned token rejection.
- Key rotation behavior.
- Emergency key retirement.
- Restart compatibility.
- No committed private keys.

## STAGE D — ACCESS JWT ISSUANCE AND VALIDATION

Implement internal access token issuance.

Access token validity:

15 minutes.

Include minimal necessary claims:

- iss
- sub
- aud
- iat
- exp
- jti
- sid
- Explicit token type
- Authentication assurance references where required

Use a dedicated human access-token audience.

Do not include:

- Passwords.
- OTPs.
- MFA secrets.
- Refresh tokens.
- Private citizen information.
- Complaint content.
- Document content.
- Unnecessary contact details.

Do not treat token-contained roles or permissions as permanently authoritative.

Integrate token validation with the current Step 3 authorization engine.

Validate:

- Signature.
- Algorithm.
- Issuer.
- Audience.
- Expiration.
- Required claims.
- Token type.
- Session ownership.
- Current session status.
- Current account status.
- Current credential version where applicable.

Use a small documented clock-skew allowance.

Reject machine tokens in human authentication contexts.

Do not issue production tokens from arbitrary user IDs supplied by HTTP requests.

### CHECKPOINT D

Test:

- Valid token.
- Expired token.
- Tampered token.
- Invalid signature.
- Incorrect issuer.
- Incorrect audience.
- Missing required claims.
- Invalid token type.
- Future-issued token outside permitted tolerance.
- Unknown session.
- Revoked session.
- Suspended account.
- Mismatched session owner.
- Machine token substitution.
- Stale credential version.
- Malformed or excessively large token.

## STAGE E — REFRESH TOKEN MANAGEMENT

Generate cryptographically secure opaque refresh tokens.

Use at least 256 bits of randomness.

Store only a secure token digest.

Implement:

- Refresh token issuance.
- Token family association.
- Single-use refresh semantics.
- Atomic token rotation.
- Previous token consumption.
- Refresh token revocation.
- Token reuse detection.
- Token family revocation.
- Session revocation on confirmed reuse.
- Automatic refresh compatibility.

A successful refresh must:

1. Validate the presented refresh token.
2. Validate its session and account.
3. Verify inactivity eligibility.
4. Atomically consume the existing token.
5. Create a replacement refresh token.
6. Issue a new access JWT.
7. Record appropriate security metadata.

Use PostgreSQL transactions and concurrency controls.

Do not depend exclusively on Redis for refresh token correctness.

Prevent simultaneous refresh requests from producing multiple independently valid successor tokens.

Document the client-side single-flight refresh requirement and safe handling of legitimate concurrent requests.

Do not silently allow unrestricted reuse of consumed tokens.

### CHECKPOINT E

Verify:

- Valid refresh.
- Successful rotation.
- Invalid token rejection.
- Revoked token rejection.
- Consumed token reuse detection.
- Token family revocation.
- Session revocation.
- Cross-session token misuse rejection.
- Atomic transaction rollback.
- Concurrent refresh safety.
- No multiple active successor tokens.
- Database failure handling.
- No raw token leakage.

## STAGE F — SESSION LIFECYCLE AND INACTIVITY

Implement:

- Session creation.
- Session validation.
- Meaningful activity tracking.
- Inactivity expiration.
- Session revocation.
- Session enumeration.
- Current session identification.
- Device session management.

Finalized policy:

- Access JWT lifetime: 15 minutes.
- Inactivity timeout: 15 minutes.
- Maximum continuously active session duration: unlimited.
- Maximum simultaneous sessions: unlimited.

Background refresh must not extend the inactivity deadline.

Health checks, automatic polling and background requests must not automatically count as meaningful user activity.

Define a server-controlled activity policy.

Do not trust an arbitrary client-provided timestamp.

Prevent an unrestricted heartbeat endpoint from defeating inactivity enforcement.

Remember-me must not bypass inactivity expiration, account suspension or future MFA requirements.

Document browser persistence behavior separately from server-side session validity.

Use an injectable clock for deterministic testing.

### CHECKPOINT F

Verify:

- Active sessions remain valid.
- Sessions expire at the inactivity boundary.
- Background refresh does not extend inactivity.
- Meaningful authorized activity updates session state.
- Continuous legitimate activity supports long-lived sessions.
- Multiple sessions remain independent.
- Remember-me does not bypass inactivity.
- Revoked sessions cannot become active again.
- Restart does not reset inactivity state.
- Concurrent activity updates do not move timestamps backwards.

## STAGE G — DEVICE AND SESSION MANAGEMENT

Implement secure session-management services.

Prepare supported API operations for:

- View current session.
- List own active sessions.
- Revoke a selected session.
- Logout current session.
- Logout all sessions.
- Retrieve safe login history.

Proposed endpoint contracts:

- GET /api/v1/auth/sessions
- DELETE /api/v1/auth/sessions/{sessionId}
- POST /api/v1/auth/logout
- POST /api/v1/auth/logout-all
- POST /api/v1/auth/refresh
- GET /api/v1/auth/me
- GET /api/v1/auth/login-history

Inspect existing API conventions before finalizing paths.

Expose endpoints only where trusted authentication and secure token handling can be enforced.

Otherwise implement internal services and document deferred endpoint activation.

Users must not enumerate or revoke another user's sessions.

Treat device descriptions and user-agent information as untrusted display metadata.

Device recognition must not become an authentication bypass.

Prepare future new-device notification events.

### CHECKPOINT G

Verify:

- Own session enumeration.
- Current session identification.
- Individual session revocation.
- Logout current session.
- Logout all sessions.
- Cross-account session access denial.
- Cross-account session revocation denial.
- Device metadata sanitization.
- No disclosure of token digests.
- No disclosure of sensitive internal metadata.
- Independent sessions remain valid after another session is revoked.

## STAGE H — SPRING SECURITY AND RBAC INTEGRATION

Integrate verified JWT authentication with the Step 3 security principal and authorization services.

Requirements:

- Validate JWT before creating an authenticated principal.
- Resolve current identity from trusted backend records.
- Validate current session state.
- Validate current account state.
- Resolve current roles and permissions.
- Preserve municipality and department jurisdiction.
- Preserve resource ownership policies.
- Preserve default-deny authorization.
- Preserve method-level security.

A cryptographically valid JWT must not automatically authorize an operation.

Suspended accounts and revoked sessions must be denied on subsequent protected requests.

Do not allow stale JWT permissions to override current database permissions.

Do not introduce Redis caches that delay security-critical revocation.

If authoritative session or account validation is unavailable, protected access must fail securely.

### CHECKPOINT H

Verify:

- Valid JWT and valid permission allow access.
- Valid JWT without permission denies access.
- Revoked session denies access.
- Suspended account denies access.
- Removed role denies access.
- Changed jurisdiction affects subsequent requests.
- Cross-department access remains denied.
- Cross-municipality access remains denied.
- Human JWT cannot establish machine identity.
- Database failures do not grant access.
- All previous RBAC and ABAC tests remain passing.

## STAGE I — SECURE BROWSER TOKEN TRANSPORT

Design secure token transport compatible with the future Netlify frontend and Render backend.

Access JWT:

- Short-lived.
- Returned only through an approved authenticated issuance or refresh flow.
- Intended for browser memory.
- Not intended for localStorage or persistent JavaScript-accessible storage.

Refresh token:

- HttpOnly cookie.
- Secure in production.
- Appropriate SameSite configuration.
- Host-only scope where practical.
- Narrow appropriate cookie path.
- Controlled persistence based on remember-me preference.

Prefer same-origin API proxy architecture for deployment.

Implement or preserve:

- CSRF protection for cookie-authenticated operations.
- Strict CORS configuration.
- Origin validation where appropriate.
- No wildcard credentialed origins.
- Cache-Control: no-store on token responses.
- Safe cookie deletion during logout.
- HTTPS production requirements.
- Secure error responses.

Development HTTP exceptions must be explicitly isolated from production.

Do not disable CSRF globally to simplify refresh or logout.

### CHECKPOINT I

Verify:

- Production cookie security attributes.
- Refresh cookie inaccessible to JavaScript.
- Correct cookie path and deletion behavior.
- CSRF rejection.
- Unauthorized origin rejection.
- No wildcard credentialed CORS.
- No token response caching.
- No token leakage through URLs.
- No token leakage through logs.
- No production insecure-cookie fallback.

## STAGE J — REDIS AND DISTRIBUTED SESSION SECURITY

Use Redis 7 only where appropriate for temporary distributed security operations.

Potential uses:

- Refresh endpoint rate limiting.
- Temporary security counters.
- Short-lived coordination.
- Security event deduplication.
- Non-authoritative temporary metadata.

PostgreSQL remains authoritative for:

- Session ownership.
- Session status.
- Refresh token consumption.
- Token family state.
- Revocation.
- Account status.
- Current permissions.

Redis failure must not restore revoked sessions or permit token reuse.

For security-sensitive rate limits, define fail-closed or explicitly bounded safe fallback behavior.

Do not introduce distributed locks as the sole protection against refresh token races.

Document compatibility with future Upstash Redis deployment.

Do not create cloud accounts or connect to external Redis services.

### CHECKPOINT J

Verify:

- Redis integration.
- Counter expiration.
- Concurrent counter operations.
- Redis restart behavior.
- Redis outage behavior.
- PostgreSQL session authority.
- Revoked sessions remain revoked.
- Refresh token rotation remains safe.
- No raw tokens stored in Redis.
- No unauthorized fallback.

## STAGE K — SECURITY EVENTS AND GURU V3 ISOLATION

Implement or extend structured security events for:

- Session creation.
- Session refresh.
- Refresh token reuse.
- Session expiration.
- Session revocation.
- Logout.
- Logout all.
- New-device recognition.
- Invalid JWT.
- Signing key rotation.
- Suspicious token activity.

Include appropriate actor references, UTC timestamps, correlation IDs and reason codes.

Do not log:

- Raw access JWTs.
- Raw refresh tokens.
- Authorization headers.
- Cookie values.
- Private signing keys.
- Passwords.
- OTPs.
- MFA secrets.
- Sensitive documents.

Prepare integration with the future audit and monitoring milestone.

GURU V3 requirements:

- No access to human JWT signing keys.
- No access to human refresh tokens.
- No access to citizen session records.
- No ability to issue human tokens.
- No ability to impersonate citizens.
- No direct PostgreSQL or Redis access.
- No dependency on Hugging Face.
- No dependency on FastAPI availability.

Human JWTs must not be forwarded to AI models.

Future machine authentication will use separate credentials, scopes and audiences in Step 10.

### CHECKPOINT K

Verify:

- Security events are generated.
- Sensitive values are redacted.
- Token reuse events are recorded.
- Session revocation events are recorded.
- GURU cannot establish a human session.
- Human tokens cannot be used as machine credentials.
- No AI service dependencies are introduced.
- No Hugging Face credentials are required.
- Confirmed critical and high-severity Step 4 findings are resolved.

Execute available dependency and secret scans.

## STAGE L — COMPLETE REGRESSION AND SECURITY TESTING

Execute:

.\mvnw.cmd clean verify

Use the appropriate backend working directory.

Run:

- JWT unit tests.
- Signing key tests.
- Token validation tests.
- Refresh token tests.
- Session lifecycle tests.
- Session inactivity tests.
- Session ownership tests.
- Session revocation tests.
- Account suspension tests.
- Spring Security integration tests.
- MockMvc tests.
- CSRF and CORS tests.
- PostgreSQL 17 Testcontainers tests.
- Redis 7 integration tests.
- Concurrent refresh tests.
- Concurrent session creation tests.
- Concurrent revocation tests.
- Database outage tests.
- Redis outage tests.
- Application restart tests.
- Step 1–3 regression tests.

Use deterministic clock-based tests instead of waiting fifteen real minutes.

Test realistic concurrent workloads of 10–50 operations where appropriate.

Do not claim thousands of simultaneous users are supported without load-test evidence.

Inspect Surefire and Failsafe reports.

Verify test-only session issuance mechanisms are excluded from the production artifact.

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
- Testcontainers results.
- Build duration.
- Actual exit code.

Fix failures and repeat the complete suite.

## STAGE M — FINAL DOCUMENTATION AND ACCEPTANCE

Create or update:

- docs/GURU-V3-STEP4-FULL.md
- docs/step-4-verification.md
- JWT architecture documentation.
- Session lifecycle documentation.
- Refresh token rotation documentation.
- Signing key management documentation.
- Device session documentation.
- Browser token transport documentation.
- Redis failure policy documentation.
- Session API contracts.
- GURU V3 authentication boundary documentation.
- Future login and MFA integration contracts.

Document:

- Actual database schema.
- Migration versions.
- JWT claims.
- Token validity.
- Signing algorithm.
- Key rotation.
- Session states.
- Inactivity rules.
- Remember-me behavior.
- Refresh concurrency behavior.
- Revocation behavior.
- Cookie attributes.
- CSRF and CORS policies.
- Implemented and deferred API endpoints.
- Required production environment variables.
- Known limitations.

Review the complete Git diff.

Verify no frontend or AI team modifications.

Verify no commits, pushes, merges or deployments.

Verify existing database volumes and protected backups remain preserved.

## FINAL ACCEPTANCE CRITERIA

Step 4 can be marked COMPLETE AND VERIFIED only when:

- Step 1–3 remain operational.
- All mandatory Stage A–M checkpoints pass.
- RS256 signing and validation work.
- Access JWT validity is fifteen minutes.
- Refresh token rotation works.
- Refresh token reuse detection works.
- Concurrent refresh operations are safe.
- Multiple independent device sessions work.
- Fifteen-minute inactivity enforcement works.
- Background refresh does not bypass inactivity.
- Immediate session revocation works.
- Account suspension prevents protected access.
- Current RBAC and ABAC permissions remain enforced.
- Secure browser token transport is verified.
- PostgreSQL remains authoritative.
- Redis failure does not bypass security.
- Human and machine authentication remain separate.
- No production authentication bypass exists.
- No plaintext credentials or refresh tokens are persisted.
- Complete regression suite passes.
- No required tests are unexpectedly skipped.
- No unresolved critical or high-severity Step 4 findings remain.
- Documentation accurately represents implemented and deferred features.

## FINAL REPORT FORMAT

Provide:

1. Executive summary.
2. Workspace and branch.
3. Baseline verification.
4. Created and modified files.
5. Database tables and migrations.
6. JWT architecture.
7. Signing key management.
8. JWT claims and validation.
9. Refresh token rotation.
10. Token reuse detection.
11. Session lifecycle.
12. Inactivity verification.
13. Multiple device session verification.
14. Revocation verification.
15. Browser cookie security.
16. RBAC and ABAC integration.
17. Redis failure handling.
18. GURU V3 isolation.
19. Positive test results.
20. Negative test results.
21. Concurrency test results.
22. Complete automated test statistics.
23. Code coverage.
24. Security audit findings.
25. Stage A–M checkpoint table.
26. Commands and exit codes.
27. Architectural decisions.
28. Deviations and limitations.
29. Remaining blockers.
30. Manual developer actions required.
31. Final milestone verdict.

Use exactly one final verdict:

COMPLETE AND VERIFIED

INCOMPLETE

BLOCKED

## STRICT SCOPE RESTRICTIONS

Do not implement:

- Citizen registration.
- Production password login.
- Officer login.
- Administrator login.
- OTP generation or delivery.
- Google OAuth integration.
- Password recovery.
- MFA enrollment.
- Guest token issuance.
- GURU machine token issuance.
- Complaint business logic.
- Complaint queues.
- Document processing.
- OCR.
- ASR.
- RAG.
- AI training.
- Hugging Face API integration.
- Frontend modifications.
- Cloud provisioning.
- Public deployment.

Complete Step 4 only.

Do not begin Step 5 without explicit developer approval.