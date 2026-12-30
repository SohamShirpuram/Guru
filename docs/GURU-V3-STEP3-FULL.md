# JANA SEVA 3.0 — GURU V3
# STEP 3 — CORE AUTHORIZATION AND RBAC

## DEVELOPER APPROVAL

Step 2 — Central Identity and Database Schema is approved based on the reported completion.

You are authorised to implement Step 3 only.

## 1. PROJECT CONTEXT

- Workspace: C:\Projects\GURU
- Repository: vidhit79/jana-seva
- Branch: feature/authentication-layer
- Current milestone: 3 of 16
- Java 21
- Existing verified Spring Boot 4.x version
- Spring Security
- PostgreSQL 17
- Redis 7
- Flyway
- Docker
- Maven
- Testcontainers

Preserve all verified Step 1 and Step 2 implementations.

Read the existing:

- docs/GURU-V3-STEP1-FULL.md
- docs/GURU-V3-STEP2-FULL.md
- Step 1 verification report
- Step 2 verification report
- Identity architecture documentation
- Database schema documentation
- GURU V3 governance documentation
- Hugging Face governance documentation

Inspect actual filenames.

Save this complete specification as:

docs/GURU-V3-STEP3-FULL.md

Verify that the saved specification contains every stage from A through M.

Do not access the previous G: drive.

## 2. OBJECTIVE

Implement the centralized runtime authorization foundation using:

- Role-Based Access Control.
- Attribute-Based Access Control.
- Explicit permissions.
- Account status enforcement.
- Municipal jurisdiction enforcement.
- Resource ownership policy foundations.
- Method-level security.
- Repository-level access restrictions.
- Human and machine identity separation.
- Default-deny authorization.
- Structured authorization decision events.

Do not implement production login, JWT issuance, OTP delivery or AI inference.

Use test-only authenticated principals to verify authorization until real authentication is implemented in later milestones.

## 3. GLOBAL EXECUTION RULES

For every stage:

1. Inspect existing implementation.
2. Identify requirements.
3. Plan changes.
4. Implement.
5. Compile.
6. Execute positive tests.
7. Execute negative tests.
8. Review security.
9. Fix failures.
10. Rerun verification.
11. Execute relevant regression tests.
12. Record commands, exit codes and evidence.

Use PASS, FAIL, BLOCKED or NOT APPLICABLE.

Explain every NOT APPLICABLE result.

Do not fabricate evidence.

Do not weaken security to pass tests.

Do not skip failing tests.

Do not modify frontend or AI team files.

Do not push, merge or deploy.

Do not introduce production authentication bypasses.

## STAGE A — BASELINE AND DATABASE VERIFICATION

Inspect:

- Workspace and Git branch.
- Existing source changes.
- Step 1 and Step 2 verification reports.
- Existing Spring Security configuration.
- Identity entities and repositories.
- Role and permission mappings.
- Municipal hierarchy.
- Machine identity schema.
- Flyway migration history.

Step 2 reported that V2–V4 migrations remain pending on the existing local development database.

Before applying them:

- Verify the target is the intended local development database.
- Inspect existing migration history.
- Create an appropriate protected local backup if existing data requires preservation.
- Verify migrations against isolated PostgreSQL 17 Testcontainers.
- Apply pending migrations through normal development startup.
- Do not reset the database.
- Do not modify applied migration files.

### CHECKPOINT A

Verify:

- Correct workspace and branch.
- PostgreSQL 17 operational.
- Redis 7 operational.
- V2–V4 migrations successfully applied or already present.
- Flyway validation passes.
- Hibernate schema validation passes.
- Existing Step 1 and Step 2 tests pass.
- No data loss or unexpected schema changes.

Stop if mandatory baseline verification fails.

## STAGE B — CENTRAL SECURITY PRINCIPAL

Implement a trusted internal security principal representation.

Support:

- Internal identity UUID.
- Identity type.
- Account status.
- Granted authorities.
- Assigned roles.
- Applicable jurisdiction.
- Authentication assurance metadata.
- Future session identifier.
- Future service identity reference.

Keep identity types distinct:

- HUMAN
- GUEST
- SERVICE

Do not accept identity, role or jurisdiction claims directly from untrusted HTTP headers or request bodies.

Do not store passwords, OTPs or private credentials in security principals.

Use immutable principal representations where practical.

Production principal creation must eventually originate from verified authentication mechanisms.

During Step 3, use test-only principal factories.

### CHECKPOINT B

Verify:

- Valid principal representation.
- Invalid identity types rejected.
- Missing identities rejected.
- Human and machine identities cannot be confused.
- Untrusted request parameters cannot establish identity.
- Sensitive credentials are absent.
- Test principal factories are unavailable in production.

## STAGE C — ACCOUNT STATUS ENFORCEMENT

Implement centralized account eligibility checks.

Use existing account states:

- PENDING_ACTIVATION
- ACTIVE
- TEMPORARILY_LOCKED
- VERIFICATION_REQUIRED
- SUSPENDED
- DEACTIVATED

Ordinary protected operations require an eligible active account.

Non-active accounts must not receive normal protected access.

Future activation and recovery endpoints will require separately defined restricted policies.

Account status must be obtained from trusted server-side identity records.

Do not rely exclusively on stale principal claims.

Prepare compatibility with future immediate session revocation.

### CHECKPOINT C

Verify:

- Active accounts are eligible for authorization.
- Pending accounts are denied normal access.
- Locked accounts are denied normal access.
- Suspended accounts are denied.
- Deactivated accounts are denied.
- Verification-required accounts cannot bypass restrictions.
- Missing accounts are denied.
- Account status changes affect subsequent authorization decisions.
- Database failures do not result in authorization bypass.

## STAGE D — ROLE AND PERMISSION ENGINE

Implement centralized role and permission resolution using the existing identity schema.

Approved human roles:

- CITIZEN
- OFFICER
- SECTION_HEAD
- DEPARTMENT_HEAD
- MUNICIPAL_ADMIN
- SECURITY_ADMIN
- SUPER_ADMIN

Separate identity authorities:

- GUEST
- GURU_SERVICE

Proposed roles:

- COLLECTOR
- AI_OPERATOR
- AI_REVIEWER

Do not activate proposed roles without explicit approval.

Implement:

- Role resolution.
- Permission resolution.
- Scoped role assignments.
- Effective permission evaluation.
- Explicit permission requirements.
- Default-deny behavior.
- Multiple-role compatibility.

Do not flatten jurisdiction-scoped permissions into unrestricted global permissions.

A permission granted in one department must not automatically apply to another department.

Do not automatically grant all permissions to administrators.

### CHECKPOINT D

Test:

- Valid role resolution.
- Valid permission resolution.
- Multiple roles.
- Missing permissions.
- Unknown roles.
- Invalid assignments.
- Revoked assignments.
- Cross-scope permission misuse.
- Proposed role restrictions.
- Human and machine authority separation.
- Permission changes affecting subsequent decisions.

## STAGE E — JURISDICTION AND ABAC ENGINE

Implement centralized jurisdiction evaluation.

Support:

- Municipality.
- Department.
- Section.
- Ward.
- Resource ownership.
- Resource assignment.
- Resource sensitivity.
- Pipeline type.
- Authentication assurance requirements.

Use trusted resource attributes obtained through backend-controlled repositories or services.

Do not trust client-supplied ownership or jurisdiction values.

Define explicit policies for municipality-wide, department-wide, section-level and ward-level assignments.

Prevent cross-municipality and cross-department privilege escalation.

Do not interpret missing scope as unrestricted global access.

Do not assume hierarchical access unless explicitly permitted.

### CHECKPOINT E

Positive tests:

- Valid municipality access.
- Valid department access.
- Valid section access.
- Valid ward access.
- Valid ownership access.
- Valid scoped assignment.

Negative tests:

- Cross-municipality access.
- Cross-department access.
- Cross-section access.
- Unauthorized ward access.
- Forged ownership.
- Missing jurisdiction.
- Invalid resource attributes.
- Combining permissions from unrelated assignments.
- Unauthorized global access.

## STAGE F — SPRING SECURITY INTEGRATION

Extend the verified Spring Security foundation.

Implement:

- Central authorization services.
- Method-level security.
- Appropriate authorization managers.
- Explicit permission evaluation.
- Standard access-denied handling.
- Standard authentication-required handling.
- Default-deny endpoint configuration.

Use supported Spring Security APIs compatible with the existing Spring Boot version.

Preserve:

- Public health endpoint.
- Restricted Actuator endpoints.
- CORS configuration.
- CSRF protection.
- Secure headers.
- Sanitized error responses.

Do not expose protected business endpoints before real authentication exists.

Use test-only endpoints or method invocations for authorization testing.

### CHECKPOINT F

Verify:

- Unauthenticated protected requests are rejected.
- Authenticated test principals without permissions are denied.
- Authorized test principals pass appropriate policy checks.
- Method-level security is enforced through actual Spring proxies.
- Self-invocation or proxy bypass risks are addressed.
- Unimplemented endpoints remain inaccessible.
- No production test endpoints exist.
- No default administrator login exists.
- Existing Step 1 security controls remain operational.

## STAGE G — SCOPED REPOSITORY ACCESS

Implement reusable scoped query foundations using existing repositories.

Requirements:

- Authorization-aware query boundaries.
- Municipality-scoped retrieval.
- Department-scoped retrieval.
- Section-scoped retrieval.
- Ward-scoped retrieval.
- Identity ownership checks.
- Scoped pagination.
- Scoped counts.
- Scoped search.

Avoid unrestricted queries followed only by frontend filtering.

Prevent insecure direct object references.

Do not expose generic public CRUD endpoints.

Do not create grievance or document business repositories during Step 3.

Use existing identity and organizational resources to demonstrate scoped access.

### CHECKPOINT G

Verify:

- Authorized records are returned.
- Unauthorized records are excluded.
- Cross-municipality records are excluded.
- Cross-department records are excluded.
- Pagination does not expose unauthorized records.
- Counts do not disclose unauthorized records.
- Manipulated UUIDs cannot bypass access policies.
- Repository and service authorization remain consistent.

## STAGE H — PRIVILEGED ROLE POLICIES

Implement authorization policy foundations for approved privileged roles.

SECTION_HEAD:

- Future officer management limited to authorized sections.
- No unauthorized department or municipality access.
- No unauthorized role escalation.

DEPARTMENT_HEAD:

- Department-scoped management permissions.
- No automatic cross-department authority.

MUNICIPAL_ADMIN:

- Explicit municipality-scoped administrative permissions.
- No automatic global authority.

SECURITY_ADMIN:

- Explicit security administration permissions.
- No automatic business decision authority.

SUPER_ADMIN:

- Explicitly approved global administrative permissions.
- No automatic bypass of security policy, audit integrity or future MFA requirements.

OFFICER:

- Explicitly assigned operational permissions.
- Jurisdiction and assignment restrictions.

Do not implement actual privileged account creation endpoints.

Prepare policy hooks for mandatory MFA and step-up authentication.

### CHECKPOINT H

Verify:

- Section heads cannot manage unrelated sections.
- Department heads cannot manage unrelated departments.
- Municipal administrators cannot access unrelated municipalities.
- Security administrators cannot automatically approve business applications.
- Officers cannot elevate their own privileges.
- Administrators cannot bypass explicit policy restrictions.
- Missing future MFA assurance fails closed for operations requiring it.
- No privileged production accounts are created.

## STAGE I — GURU V3 MACHINE AUTHORIZATION

Implement the machine authorization policy foundation.

Machine identities must use separate permissions and audiences.

Support future narrowly scoped operations:

- Grievance analysis.
- Classification.
- Summarization.
- Document OCR.
- Document extraction.
- Document checking.
- Speech transcription.
- Knowledge retrieval.
- Workflow assessment.
- AI result submission.

Do not grant machine identities:

- Human administrative roles.
- Account management permissions.
- Password access.
- OTP access.
- MFA secret access.
- Authentication database access.
- Direct complaint resolution authority.
- Document approval authority.
- Unauthorized queue modification.
- Citizen impersonation.
- Unrestricted document retrieval.

AI-generated recommendations must never be interpreted as trusted authorization decisions.

Prepare separate authorization contexts for Spring Boot to FastAPI requests and future FastAPI callbacks.

Do not issue real machine tokens yet.

### CHECKPOINT I

Using test-only service principals, verify:

- Approved machine scopes can be evaluated.
- Missing scopes are denied.
- Suspended services are denied.
- Machine identities cannot assume human roles.
- Human administrative roles cannot automatically become machine credentials.
- Incorrect audience or identity context is denied where applicable.
- GURU cannot approve or reject official applications.
- GURU cannot elevate privileges.
- GURU cannot obtain authentication secrets.
- Human authorization remains independent of AI availability.

## STAGE J — PIPELINE AND HUGGING FACE POLICY FOUNDATIONS

Preserve future authorization requirements for both pipelines.

Pipeline A:

- Guest eligibility for minor grievances.
- Authentication required for major grievances.
- Citizen ownership.
- Explicit citizen confirmation.
- Officer jurisdiction.
- Sensitive-case human review.

Pipeline B:

- Authenticated citizen access.
- Private document ownership.
- Authorized document retrieval.
- Officer jurisdiction.
- Official approval and rejection permissions.
- Sensitive document access restrictions.

Hugging Face:

- Separate dataset access permissions.
- Separate model artifact permissions.
- Restricted dataset export.
- Restricted model promotion.
- No automatic export of citizen records.
- No access to authentication credentials.
- No authentication dependency on external model hosting.

Implement reusable policy primitives and document future integration contracts.

Do not create actual business workflows.

Do not connect to Hugging Face.

Do not require the trained AI model.

### CHECKPOINT J

Verify policy-level positive and negative cases.

Verify:

- Pipeline permissions cannot be confused.
- Guest policies cannot authorize document applications.
- AI recommendations cannot replace human decisions.
- Unauthorized dataset export is denied by the proposed policy contract.
- Unapproved model promotion is denied by the proposed policy contract.
- No external AI credentials are required.

Clearly distinguish tested policy foundations from future end-to-end enforcement.

## STAGE K — AUTHORIZATION EVENTS AND SECURITY AUDIT

Implement structured authorization decision event foundations.

Include appropriate metadata:

- Actor identity reference.
- Identity type.
- Requested permission.
- Resource type.
- Resource reference where appropriate.
- Jurisdiction.
- Decision.
- Reason code.
- UTC timestamp.
- Correlation ID.

Do not log credentials, private documents, access tokens or sensitive complaint content.

Prepare compatibility with the future append-only audit module.

Review:

- Broken access control.
- Horizontal privilege escalation.
- Vertical privilege escalation.
- Insecure direct object references.
- Role confusion.
- Scope confusion.
- Stale authorization decisions.
- Unsafe caching.
- Race conditions.
- Fail-open behavior.
- Repository query bypass.
- Sensitive information disclosure.
- Machine identity misuse.

PostgreSQL remains authoritative for identity and permission state.

Do not introduce Redis authorization caching that permits stale privileges.

Execute available dependency and secret scans.

### CHECKPOINT K

Verify:

- Authorization denial events are generated appropriately.
- Sensitive information is excluded.
- Decision reason codes are consistent.
- Public error responses do not disclose internal policy details.
- Confirmed critical and high-severity Step 3 findings are resolved.
- No hardcoded credentials or production bypasses exist.

## STAGE L — COMPLETE REGRESSION AND CONCURRENCY TESTING

Execute:

.\mvnw.cmd clean verify

Use the appropriate backend working directory.

Run:

- Unit tests.
- PostgreSQL integration tests.
- Spring Security integration tests.
- MockMvc tests.
- Method-level authorization tests.
- Scoped repository tests.
- Positive authorization tests.
- Negative authorization tests.
- Cross-jurisdiction tests.
- Privilege escalation tests.
- Machine identity isolation tests.
- Account status change tests.
- Concurrent authorization and permission change tests.
- Previous Step 1 and Step 2 regression tests.

Use real PostgreSQL 17 Testcontainers.

Preserve Redis 7 integration.

Verify that test authentication mechanisms are excluded from the production application.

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
- Concurrency test results.
- Testcontainers results.
- Build duration.
- Actual exit code.

Inspect Surefire and Failsafe reports.

Fix failures and repeat the complete suite.

## STAGE M — FINAL DOCUMENTATION AND ACCEPTANCE

Create or update:

- docs/GURU-V3-STEP3-FULL.md
- docs/step-3-verification.md
- Authorization architecture documentation.
- RBAC permission matrix.
- ABAC and jurisdiction policy documentation.
- Security principal documentation.
- Scoped repository documentation.
- Privileged role policy documentation.
- GURU machine authorization documentation.
- Pipeline authorization contracts.
- Future JWT integration requirements.

Document:

- Actual implemented permissions.
- Role and scope relationships.
- Authorization decision flow.
- Account status enforcement.
- Known limitations.
- Proposed roles awaiting approval.
- Future authentication dependencies.
- Security decisions.

Review the complete Git diff.

Verify frontend and AI team files remain unchanged.

Verify no push, merge or deployment occurred.

## FINAL ACCEPTANCE CRITERIA

Step 3 can be marked COMPLETE AND VERIFIED only when:

- Step 1 and Step 2 remain operational.
- Pending local identity migrations are safely applied.
- All mandatory Stage A–M checkpoints pass.
- Central security principal foundation exists.
- Account status enforcement works.
- RBAC permission evaluation works.
- ABAC jurisdiction evaluation works.
- Method-level security works.
- Scoped repository access works.
- Cross-jurisdiction access is denied.
- Privilege escalation tests pass.
- Human and machine identities remain separate.
- GURU authorization boundaries are preserved.
- Production authentication bypasses are absent.
- Complete regression tests pass.
- No required tests are unexpectedly skipped.
- No unresolved critical or high-severity Step 3 findings remain.
- Documentation accurately represents implemented and deferred features.

## FINAL REPORT FORMAT

Provide:

1. Executive summary.
2. Workspace and branch.
3. Baseline verification.
4. Local database migration status.
5. Created and modified files.
6. Authorization architecture.
7. Role and permission matrix.
8. Jurisdiction policy matrix.
9. Security principal design.
10. Account status enforcement results.
11. Scoped repository verification.
12. Privileged role verification.
13. GURU machine authorization verification.
14. Pipeline authorization compatibility.
15. Positive test results.
16. Negative test results.
17. Concurrency test results.
18. Complete automated test statistics.
19. Code coverage.
20. Security audit findings.
21. Stage A–M checkpoint table.
22. Commands executed and exit codes.
23. Architectural decisions.
24. Deviations.
25. Remaining blockers.
26. Manual developer actions required.
27. Final milestone verdict.

Use exactly one final verdict:

COMPLETE AND VERIFIED

INCOMPLETE

BLOCKED

## STRICT SCOPE RESTRICTIONS

Do not implement:

- Production citizen registration or login.
- Officer login.
- Administrator login.
- JWT issuance.
- Refresh token rotation.
- Session management.
- OTP generation or delivery.
- Google OAuth integration.
- Password recovery.
- MFA enrollment.
- Actual GURU service token issuance.
- Grievance processing.
- Complaint queues.
- Document application processing.
- OCR.
- ASR.
- RAG.
- AI training.
- Hugging Face API integration.
- Frontend changes.
- Public deployment.

Complete Step 3 only.

Do not begin Step 4 without explicit developer approval.