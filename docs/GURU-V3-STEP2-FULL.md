# JANA SEVA 3.0 — GURU V3
# STEP 2: CENTRAL IDENTITY AND DATABASE SCHEMA

## DEVELOPER APPROVAL

Step 1 — Secure Project and Infrastructure Foundation is approved based on the completed verification report.

You are authorised to begin Step 2 only.

## 1. PROJECT CONTEXT

- Workspace: C:\Projects\GURU
- Repository: vidhit79/jana-seva
- Branch: feature/authentication-layer
- Current milestone: Step 2 of 16
- Java 21
- Existing verified Spring Boot 4.x version
- PostgreSQL 17
- Redis 7
- Docker and Docker Compose
- Maven
- Spring Data JPA
- Flyway
- Testcontainers

Preserve the verified Step 1 implementation.

Read:

- docs/GURU-V3-STEP1-FULL.md
- Existing Step 1 verification report
- Existing architecture decisions
- Existing GURU and Hugging Face governance documents

Inspect actual filenames before reading.

Save this Step 2 specification as docs/GURU-V3-STEP2-FULL.md.

Do not access the previous G: drive.

## 2. OBJECTIVE

Implement the central identity database foundation required for future citizen, officer, administrator, guest and machine authentication.

Implement:

- Database schema.
- Flyway migrations.
- JPA entities.
- Repositories.
- Identity enums.
- Database constraints.
- Identity normalization.
- Municipal hierarchy.
- Scoped role assignments.
- Account lifecycle representation.
- Secure credential storage structure.
- Machine identity separation.
- Automated verification.

Do not implement complete login, JWT issuance, OTP delivery, MFA enrollment or business workflows.

## 3. GLOBAL EXECUTION RULES

For every stage:

1. Inspect existing implementation.
2. Identify requirements and dependencies.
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

Do not weaken constraints or disable tests to obtain passing results.

Do not modify frontend or AI team files.

Do not push, merge or deploy.

Use synthetic test identities only.

## STAGE A — BASELINE AND REPOSITORY VERIFICATION

Inspect:

- Current workspace.
- Git remote and branch.
- Uncommitted changes.
- Step 1 verification report.
- Existing Java package structure.
- Existing Flyway migrations.
- Existing PostgreSQL schema.
- Existing Docker services.
- Existing tests.
- Existing dependency versions.

Do not assume the database is empty.

Do not modify previously applied migration files.

Determine the next valid Flyway migration version.

### CHECKPOINT A

Verify:

- Correct workspace.
- Correct repository and branch.
- Step 1 foundation preserved.
- PostgreSQL 17 operational.
- Redis 7 operational.
- Docker operational.
- Existing migrations valid.
- Existing automated regression suite passes.

Record actual baseline test counts.

Stop if mandatory baseline verification fails.

## STAGE B — CENTRAL IDENTITY DESIGN

Design a centralized human identity model.

Proposed tables:

- users
- user_credentials
- user_contacts
- external_identities
- citizen_profiles
- officer_profiles
- admin_profiles

Use immutable UUID primary identifiers.

Keep public officer identifiers separate from internal UUIDs.

A human account may support multiple authentication methods without creating duplicate user records.

Support future:

- Email/password.
- Mobile/password.
- Email OTP.
- SMS OTP.
- WhatsApp OTP.
- Google OAuth2/OIDC.
- Passwordless accounts.
- Privileged accounts.
- Multiple device sessions.

Do not store passwords directly in users.

Do not require every user to have a password credential.

Do not use email addresses or phone numbers as primary keys.

Do not use Aadhaar as an authentication identifier.

Design an ER diagram and document all cardinalities.

### CHECKPOINT B

Verify:

- Human identity is centralized.
- Passwordless identities are supported.
- Citizen, officer and administrator profiles are separated appropriately.
- Duplicate accounts can be prevented through verified identifiers.
- External authentication identities are independently represented.
- Sensitive credentials are separated from profile information.
- Guest and machine identities are not incorrectly represented as ordinary citizens.

## STAGE C — MUNICIPAL ORGANIZATIONAL HIERARCHY

Implement:

- municipalities
- departments
- sub_departments
- wards
- officer_assignments

Support:

- Multiple municipalities.
- Multiple departments per municipality.
- Multiple sections per department.
- Multiple officers per section.
- Multiple wards.
- Multiple valid officer assignments.
- Department-level assignments.
- Section-level assignments.
- Ward-level jurisdiction where applicable.

Support future public identifiers such as:

- JS-WAT-001
- JS-WAT-001-LEAK
- JS-WAT-001-LEAK-O001

These are illustrative identifiers, not mandatory hardcoded values.

Do not hardcode a fixed number of departments, sections or officers.

Enforce valid organizational relationships using database constraints and transactional validation.

Prevent cross-municipality and cross-department assignment inconsistencies.

### CHECKPOINT C

Execute positive tests for:

- Multiple municipalities.
- Multiple departments.
- Multiple sections.
- Multiple officers.
- Valid ward assignments.
- Valid organizational assignments.

Execute negative tests for:

- Nonexistent municipality.
- Nonexistent department.
- Invalid section.
- Cross-municipality assignment.
- Cross-department section assignment.
- Invalid ward jurisdiction.
- Duplicate identifiers.
- Invalid foreign keys.

Verify failed transactions do not leave partial records.

## STAGE D — ROLES AND PERMISSIONS

Implement:

- roles
- permissions
- role_permissions
- user_role_assignments

Seed approved role definitions:

- CITIZEN
- OFFICER
- SECTION_HEAD
- DEPARTMENT_HEAD
- MUNICIPAL_ADMIN
- SECURITY_ADMIN
- SUPER_ADMIN

Represent GUEST and GURU_SERVICE in the authorization design without allowing them to become ordinary human account roles.

Reserve proposed roles:

- COLLECTOR
- AI_OPERATOR
- AI_REVIEWER

These proposed roles must not receive broad production permissions until their authority is explicitly approved.

Support future authorization using:

- Role.
- Permission.
- Municipality.
- Department.
- Section.
- Ward.
- Ownership.
- Case assignment.
- Pipeline type.
- Document sensitivity.
- Authentication assurance.

Implement appropriate identity-type and assignment-scope constraints.

Do not implement the complete runtime RBAC engine yet.

Do not create default administrator accounts.

Do not grant unrestricted permissions automatically.

### CHECKPOINT D

Verify:

- Role definitions are unique.
- Permission definitions are unique.
- Role-permission mappings cannot be duplicated.
- Invalid role assignments are rejected.
- Invalid jurisdiction assignments are rejected.
- Human users cannot receive machine-only identities.
- Machine services cannot receive privileged human roles.
- Proposed roles receive no unintended permissions.
- No default administrator account exists.

Test duplicate and concurrent assignment operations.

## STAGE E — CONTACTS AND EXTERNAL IDENTITIES

Implement secure identity normalization.

Email:

- Trim surrounding whitespace.
- Apply documented normalization rules.
- Preserve appropriate original display values.
- Do not apply unsafe provider-specific alias assumptions.
- Maintain verification status and verification timestamps.

Mobile:

- Normalize valid phone numbers to E.164.
- Support Indian mobile numbers.
- Reject malformed identifiers.
- Maintain verification metadata.

External identities:

- Store identity provider.
- Store provider issuer where applicable.
- Store stable provider subject.
- Enforce uniqueness of provider identity.
- Support future Google OIDC integration.

Do not automatically link accounts solely because an external provider supplies the same email address.

Do not allow an unverified contact to permanently reserve another person's identity without a controlled verification and expiry policy.

Do not store Google passwords or unnecessary provider access tokens.

### CHECKPOINT E

Test:

- Valid email normalization.
- Invalid email rejection.
- Valid mobile normalization.
- Invalid mobile rejection.
- Duplicate verified identifiers.
- Verification state integrity.
- External provider subject uniqueness.
- Passwordless account persistence.
- Concurrent identity creation.
- Safe handling of unverified contact claims.

Document future account-linking security requirements.

## STAGE F — CREDENTIAL STORAGE AND ACCOUNT LIFECYCLE

Implement:

- user_credentials
- account_invitations
- account_status_history

Support account states:

- PENDING_ACTIVATION
- ACTIVE
- TEMPORARILY_LOCKED
- VERIFICATION_REQUIRED
- SUSPENDED
- DEACTIVATED

Prepare credential storage for future Argon2id password hashing.

Store encoded password hashes only.

Do not store plaintext passwords.

Store invitation token digests only.

Support invitation expiry and single-use state representation.

Record:

- Creation timestamps.
- Update timestamps.
- Account status changes.
- Authorised actor references where applicable.
- Status change reason.
- Credential version or equivalent future revocation support.

Use UTC timestamps.

Do not implement actual password reset or invitation delivery yet.

Do not create production accounts.

### CHECKPOINT F

Verify:

- Valid account states persist.
- Invalid account states are rejected.
- Passwordless accounts remain valid.
- Credential hashes are not exposed through public serialization.
- Invitation digests are not exposed.
- Expired and consumed invitation states are representable.
- Account status history preserves required references.
- Failed lifecycle transactions roll back correctly.
- No plaintext credentials are present in migrations, logs or test reports.

Document future runtime lifecycle enforcement separately.

## STAGE G — GURU V3 MACHINE IDENTITY FOUNDATION

Implement:

- service_accounts
- service_permissions

If additional mapping tables are necessary, document their purpose.

Keep machine identities separate from human identities.

Prepare future service identities for:

- Spring Boot to FastAPI.
- Separately scoped FastAPI callbacks, if required.
- Restricted AI processing operations.

Future machine scopes may include:

- ai:grievance:analyze
- ai:grievance:classify
- ai:grievance:summarize
- ai:document:ocr
- ai:document:extract
- ai:document:check
- ai:speech:transcribe
- ai:knowledge:retrieve
- ai:workflow:assess
- ai:result:return

Do not grant these permissions automatically to every service.

Machine identities must support future:

- Activation.
- Suspension.
- Revocation.
- Credential rotation.
- Restricted scopes.
- Separate token audiences.
- Auditability.

Do not store plaintext service credentials.

Do not create a default production service secret.

Do not provide GURU with PostgreSQL or Redis credentials.

Do not implement actual machine token issuance.

### CHECKPOINT G

Verify:

- Machine identities are separate from human accounts.
- Machine identifiers are unique.
- Machine permissions are restricted.
- Invalid human-role mappings are rejected.
- No default service credentials exist.
- No AI database access is introduced.
- Human identity persistence is independent of FastAPI availability.
- Human identity persistence is independent of Hugging Face availability.

## STAGE H — PIPELINE AND HUGGING FACE SECURITY COMPATIBILITY

Preserve authorization compatibility for:

Pipeline A:

- Guest eligibility for minor grievances.
- Citizen authentication for major grievances.
- Citizen confirmation.
- Officer jurisdiction.
- Sensitive-case review.

Pipeline B:

- Authenticated citizen access.
- Private document ownership.
- Authorised officer review.
- Official approval and rejection permissions.
- Sensitive document access auditing.

Hugging Face:

- Private dataset and model repositories.
- Independent service credentials.
- Approved dataset access.
- Restricted export permissions.
- Restricted model promotion permissions.
- No automatic export of authentication records.
- No automatic export of live citizen complaints.
- No authentication dependency on Hugging Face.

Do not create grievance, application, document processing or AI training business tables.

Do not import grievance spreadsheets.

Do not connect to Hugging Face.

Do not require AI API credentials.

### CHECKPOINT H

Verify:

- Identity schema supports future pipeline authorization.
- Guest identity boundaries are documented.
- Document access requirements are documented.
- AI cannot obtain human approval authority through machine identity assignments.
- No authentication data is exported.
- No sensitive datasets are tracked.
- No AI model dependencies are added.

Distinguish schema compatibility from future runtime authorization enforcement.

## STAGE I — FLYWAY DATABASE IMPLEMENTATION

Implement additive, versioned Flyway migrations.

Inspect existing migration history before selecting version numbers.

Requirements:

- UUID primary keys.
- Appropriate foreign keys.
- Unique constraints.
- Check constraints.
- Required NOT NULL constraints.
- Appropriate indexes.
- UTC-compatible timestamp types.
- Explicit deletion behavior.
- No uncontrolled cascade deletion.
- No destructive schema reset.
- No modification of applied migrations.
- No default production users.
- No plaintext secrets.

Use database constraints wherever feasible.

Use transactional application validation for rules that cannot safely be expressed through ordinary database constraints.

Avoid relying exclusively on Java validation for critical data integrity.

### CHECKPOINT I

Using PostgreSQL 17 Testcontainers, verify:

- Fresh migration from an empty database.
- Upgrade from the verified Step 1 schema.
- Existing migration checksum preservation.
- Flyway validation.
- Repeat startup.
- Hibernate schema validation.
- Constraint enforcement.
- Foreign key integrity.
- Transaction rollback.
- Concurrent duplicate prevention.
- Reference data uniqueness.
- No unexpected destructive migration.

Inspect actual PostgreSQL schema metadata.

## STAGE J — JPA ENTITIES AND REPOSITORIES

Implement Java entities and repositories matching the verified schema.

Requirements:

- Correct entity mappings.
- Explicit relationships.
- Appropriate lazy loading.
- Safe transaction boundaries.
- No unsafe entity serialization.
- No credentials included in toString methods.
- No accidental credential logging.
- DTO separation where applicable.
- Scoped repository query foundations.
- Appropriate optimistic locking where justified.
- Safe handling of concurrent updates.

Do not expose generic public CRUD endpoints for identity tables.

Do not implement unfinished login endpoints.

### CHECKPOINT J

Execute repository integration tests against real PostgreSQL 17.

Verify:

- Entity persistence.
- Entity retrieval.
- Identity normalization.
- Profile relationships.
- Organizational hierarchy.
- Role relationships.
- Scoped assignments.
- Machine identity separation.
- Duplicate prevention.
- Invalid foreign key rejection.
- Transaction rollback.
- Concurrent update behavior.
- Sensitive field serialization protection.

Do not substitute mock-only or H2 results for PostgreSQL integration verification.

## STAGE K — SECURITY AUDIT

Review:

- Identity duplication.
- Account linking.
- Privilege escalation.
- Cross-municipality access.
- Cross-department assignments.
- Invalid role assignments.
- Human and machine identity confusion.
- Credential exposure.
- Invitation token exposure.
- Excessive database privileges.
- SQL injection risks.
- Unsafe cascade deletion.
- Sensitive entity serialization.
- Race conditions.
- Migration integrity.
- Hardcoded secrets.
- Sensitive dataset tracking.
- GURU V3 isolation.
- Hugging Face isolation.

Execute available secret and dependency scans.

Classify findings:

- Critical.
- High.
- Medium.
- Low.
- Informational.

Resolve confirmed critical and high-severity findings relevant to Step 2.

### CHECKPOINT K

Verify all identified security requirements with actual evidence.

Do not claim that future authentication controls are already implemented.

Report unresolved findings and limitations.

## STAGE L — COMPLETE REGRESSION TESTING

Execute:

.\mvnw.cmd clean verify

Use the appropriate backend working directory.

Inspect Surefire and Failsafe reports.

Verify:

- All Step 1 regression tests pass.
- All new Step 2 unit tests pass.
- All PostgreSQL integration tests pass.
- Redis integration remains operational.
- Flyway migrations pass.
- Testcontainers executes successfully.
- Negative security tests pass.
- Concurrency tests pass.
- No required tests are unexpectedly skipped.
- Application starts successfully.

Report actual:

- Unit test count.
- Integration test count.
- Passed tests.
- Failed tests.
- Errors.
- Skipped tests.
- Line coverage.
- Branch coverage.
- Build duration.
- Exit code.

Fix failures and rerun the complete suite.

## STAGE M — FINAL DOCUMENTATION AND ACCEPTANCE

Create or update:

- docs/GURU-V3-STEP2-FULL.md
- docs/step-2-verification.md
- Identity architecture documentation.
- Database ER diagram.
- Database table reference.
- Migration documentation.
- Role and permission reference.
- Municipal hierarchy documentation.
- Identity normalization policy.
- Machine identity security documentation.
- Account lifecycle documentation.

Document:

- Actual database tables.
- Columns and data types.
- Primary keys.
- Foreign keys.
- Constraints.
- Indexes.
- Relationships.
- Deletion policies.
- Security boundaries.
- Architectural decisions.
- Proposed roles awaiting approval.
- Future runtime security requirements.

Review the complete Git diff.

Verify that frontend and AI team files remain unchanged.

Verify no push, merge or deployment occurred.

## FINAL ACCEPTANCE CRITERIA

Step 2 can be marked COMPLETE AND VERIFIED only when:

- Step 1 remains operational.
- All mandatory Stage A–M checks pass.
- Identity schema is implemented.
- Municipal hierarchy is implemented.
- Role and permission schema is implemented.
- Human and machine identities remain separate.
- Database constraints reject invalid records.
- Flyway migrations pass.
- Hibernate schema validation passes.
- Positive and negative tests pass.
- Concurrency tests pass.
- Complete regression suite passes.
- No required tests are unexpectedly skipped.
- No unresolved critical or high-severity Step 2 security findings remain.
- No plaintext credentials or sensitive datasets are tracked.
- Documentation matches the actual implementation.

## FINAL REPORT FORMAT

Provide:

1. Executive summary.
2. Workspace and branch.
3. Existing baseline results.
4. Created and modified files.
5. Actual database tables.
6. ER diagram.
7. Flyway migration versions.
8. Database constraints.
9. Indexes.
10. Role definitions.
11. Municipal hierarchy.
12. Identity normalization results.
13. Machine identity verification.
14. Positive test results.
15. Negative test results.
16. Concurrency test results.
17. Complete automated test statistics.
18. Code coverage.
19. Security audit findings.
20. Stage A–M checkpoint table.
21. Commands executed and exit codes.
22. Architectural decisions.
23. Deviations.
24. Remaining blockers.
25. Manual developer actions required.
26. Final milestone verdict.

Use exactly one final verdict:

COMPLETE AND VERIFIED

INCOMPLETE

BLOCKED

## STRICT SCOPE RESTRICTIONS

Do not implement:

- Citizen login or registration endpoints.
- Officer login.
- Administrator login.
- Runtime JWT issuance.
- Refresh token rotation.
- OTP delivery.
- Google OAuth integration.
- Password recovery.
- MFA enrollment.
- GURU service token issuance.
- Complete runtime RBAC enforcement.
- Grievance business logic.
- Complaint queues.
- Document application processing.
- OCR.
- ASR.
- RAG.
- AI training.
- Hugging Face API integration.
- Frontend modifications.
- Public deployment.

Complete Step 2 only.

Do not begin Step 3 without explicit developer approval.