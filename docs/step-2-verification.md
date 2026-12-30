# Step 2 · Central identity and database schema

**COMPLETE AND VERIFIED** within the local persistence scope. No runtime authentication or authorization decisions, data export, deployment or Step 3 activity. All data created by tests is synthetic and disposable. The persistent development database remains at V1.

[Specification](GURU-V3-STEP2-FULL.md) · [ER diagram, cardinalities and policies](identity-architecture.md) · [All tables, constraints and indexes](identity-tables.md)

## Stage record

Windows, C:\Projects\GURU, https://github.com/vidhit79/jana-seva.git, feature/authentication-layer. Java 21, Spring Boot 4.2.1. Inspected the Step 1 specification, report, architecture and GURU/HF governance, working tree, wrapper, dependencies, packages, resources, tests and Compose. Existing Step 1 changes were uncommitted. No checkout or history changes. The additive migrations share the existing foundation schema. The design and implementation checks B–J use the same real-store fixtures, with focused positive and rejection cases and a common final regression.

| Stage | Result | Evidence |
|---|---|---|
| A | PASS | Get-Location, git remote get-url origin, git status -sb, git ls-files -co --exclude-standard, docker compose ps, docker compose exec -T redis redis-cli ping (PONG), PostgreSQL catalog and history queries. Only flyway_schema_history in foundation, V1 successful checksum -964167677 before and after. Baseline 30/30. |
| B | PASS | passwordlessAndClaims, externalSubjectAndProfiles, emptyByDefault. One UUID supports separate optional profiles, contacts and external identities. No default credentials or grants. |
| C | PASS | hierarchy stores two municipalities, multiple units, two officers, department and ward-specific assignments. Wrong parents, non-existent IDs, moved bindings and duplicates rejected. Failed transaction left no TEMP municipality. |
| D | PASS | permissions, hierarchy, concurrentGrants, municipalAdministratorAndCallback. Seven unique role definitions. Self, municipal, global, department and section profile checks. Invalid scopes, role pairs, grants and reserved codes rejected. |
| E | PASS | IdentifiersTest, passwordlessAndClaims, concurrentCreation and externalSubjectAndProfiles. Indian national and international input, preserved plus aliases, malformed rejection, competing claims, expiry, immutable verified contact, duplicate mobile and exact issuer/subject. |
| F | PASS | lifecycleAndRollback, invitations, optimisticUpdates and noSecretSerialization. Six states accepted, invalid state/hash/digest rejected, actor FK failure rolls back status, history deletion denied. Expiry and single use tested. |
| G | PASS | machines and municipalAdministratorAndCallback. Duplicate service, missing credential on activation, invalid human role, mismatched audience, duplicate and unauthorized scopes rejected. Rotation/version, suspension and terminal revocation verified. |
| H | PASS | Reviewed [GURU](guru.md) and identity boundaries for both pipelines. No model dependency, token forwarding, new datasets or AI access. git grep --no-index -ilE 'huggingface\|hf_token\|fastapi\|inference' -- backend/src/main exited 1 (no matches). Internal-network TLS startup without AI services. Live AI and HF tests NOT APPLICABLE because the specification prohibits connections. |
| I | PASS | FoundationIT fresh database, repeat migration, invalid migration rejection and V1 checksum. IdentityIT starts at V1, then Spring upgrades to V4 and validates JPA mappings. Actual catalog assertions cover 20 tables, 20 UUID IDs, RESTRICT foreign keys and verified_identifier. |
| J | PASS | JPA writer, lazy profile links, scoped repository fetch, two competing transactions per unique grant/contact (one commit each), stale detached update rejected. No public entity endpoints. |
| K | PASS | Restricted database role test, audit and scans below. |
| L | PASS | 47/47, including all 30 Step 1 cases. PostgreSQL 17 and Redis 7 actual Testcontainers, no H2. Both Compose stores healthy. |
| M | PASS | Compared attachment SHA-256 with saved specification, git diff --check, git diff -- README.md, git status --short --untracked-files=all and candidate inventory including untracked source. README line-ending warning only. No frontend or AI changes, push, merge or deployment. |

## Commands and results

All commands exited 0 except the documented no-match and raw scanner results. Run from backend for the wrapper and repository root otherwise. Logs retained under ignored .local. No secrets are needed for the isolated suite.

- Repeated `.\mvnw.cmd -B -ntp clean verify` after each implementation group. s2baseline.log 30 passed in 35.175 s. s2schema.log 30 in 48.409 s. s2cases.log 44 in 54.360 s. s2priv.log 46 in 54.283 s. s2final.log 47 in 55.213 s. All exited 0.
- Final Surefire XML shows CompatibilityTest 2, EnvironmentGuardTest 2, ErrorsTest 1 and IdentifiersTest 3. Failsafe XML shows FoundationIT 26 and IdentityIT 13. Discovered and executed 47, passed 47, failed 0, errors 0, skipped 0. JaCoCo XML 153/156 lines (98.08%), 50/62 branches (80.65%). The original V1 assertion was expanded to check four SQL versions and the known V1 checksum.
- `docker build --progress=plain -t jana-step2:check backend` and `infra/production-smoke.py` streamed to Python with only the local image tag substituted. Production profile connected over TLS with separate roles, UID 10001, UP, sample 314.1 MiB / 512 MiB, peak 341057536 bytes. Docker stop returned 143 for the JVM, OOMKilled false. No capacity claim.
- Live read-only psql via docker compose exec as municipal_migration ran `SELECT version,checksum,success FROM foundation.flyway_schema_history`. No shared schema updates. The next ordinary startup applies V2–V4. Use a maintenance window with an appropriate backup before applying outside tests.
- `pwsh -File backend/scan.ps1` checked 168 Maven coordinates against OSV, no matches. No dependency change. Docker Gitleaks with --network none and read-only mounts, git --redact --no-banner --log-opts=--all /src scanned nine commits. dir --redact --no-banner -v /src scanned git ls-files -co --exclude-standard candidates. Raw exit 1 for only the two known generic-api-key fingerprints on line 33 of the two identical Step 1 specifications (route prose). Repeated with --gitleaks-ignore-path /reviewed limited to those exact two fingerprints, exit 0. No blanket project exclusion. Checked logs and XML for synthetic log sentinel, Argon2 PHC, HF and private-key markers, zero matches. No tracked sensitive datasets or production secrets found.

## Security review and decisions

- Critical/high unresolved: none identified. Initial runtime privileges allowed direct status changes and insertion of a verified contact. V4 narrows insert columns, removes status updates and restricts initial events and pending state. applicationPrivileges runs as municipal_app, flushes a valid JPA transaction and verifies SQLSTATE 42501 on eight forbidden operations. Runtime grants exclude credential reads and grant changes.
- Medium residual: the migration owner is a privileged trust boundary. It can provision reference data and bypass RLS. Do not expose that role to AI, clients or request handlers. Protect deployment secrets and separate migration execution before deployment.
- Low: pending claims require future throttling and expiry cleanup. The partial unique index prevents pending claims from reserving a verified identifier. Display email is sensitive. Backend read access requires future object-level enforcement.
- Informational: parameter binding for application operations, static query structures, no cascade deletes, no implicit grants. Tests construct SQL only from internal fixture fragments. No secrets in entity string representations. Scans exclude ignored operator settings, unknown vulnerabilities, build plugin internals and OS packages. Format checks cannot validate entropy or proof of ownership.
- Seven human roles only. Guest and service principals deliberately excluded from the role table. Two inert human permission codes, no role mappings seeded. Scopes for separate machine audiences enforced directly. No runtime RBAC, automated account linking, status transition engine, password calculation, delivery or token issuance. See architecture for assumptions. No mandatory manual actions or blockers.

## File inventory

Modified README.md and backend/src/test/java/com/janaseva/FoundationIT.java. Added 39 files.

```
backend/src/main/java/com/janaseva/auth/identity/AccountInvitation.java
backend/src/main/java/com/janaseva/auth/identity/AccountState.java
backend/src/main/java/com/janaseva/auth/identity/AccountStatusHistory.java
backend/src/main/java/com/janaseva/auth/identity/AdminProfile.java
backend/src/main/java/com/janaseva/auth/identity/Audience.java
backend/src/main/java/com/janaseva/auth/identity/CitizenProfile.java
backend/src/main/java/com/janaseva/auth/identity/ContactKind.java
backend/src/main/java/com/janaseva/auth/identity/Department.java
backend/src/main/java/com/janaseva/auth/identity/ExternalIdentity.java
backend/src/main/java/com/janaseva/auth/identity/Identifiers.java
backend/src/main/java/com/janaseva/auth/identity/IdentityRecord.java
backend/src/main/java/com/janaseva/auth/identity/IdentityRepositories.java
backend/src/main/java/com/janaseva/auth/identity/IdentityWriter.java
backend/src/main/java/com/janaseva/auth/identity/Municipality.java
backend/src/main/java/com/janaseva/auth/identity/OfficerAssignment.java
backend/src/main/java/com/janaseva/auth/identity/OfficerProfile.java
backend/src/main/java/com/janaseva/auth/identity/Permission.java
backend/src/main/java/com/janaseva/auth/identity/Role.java
backend/src/main/java/com/janaseva/auth/identity/RoleCode.java
backend/src/main/java/com/janaseva/auth/identity/RolePermission.java
backend/src/main/java/com/janaseva/auth/identity/Scope.java
backend/src/main/java/com/janaseva/auth/identity/ServiceAccount.java
backend/src/main/java/com/janaseva/auth/identity/ServicePermission.java
backend/src/main/java/com/janaseva/auth/identity/ServiceState.java
backend/src/main/java/com/janaseva/auth/identity/SubDepartment.java
backend/src/main/java/com/janaseva/auth/identity/User.java
backend/src/main/java/com/janaseva/auth/identity/UserContact.java
backend/src/main/java/com/janaseva/auth/identity/UserCredential.java
backend/src/main/java/com/janaseva/auth/identity/UserRoleAssignment.java
backend/src/main/java/com/janaseva/auth/identity/Ward.java
backend/src/main/resources/db/migration/V2__identity.sql
backend/src/main/resources/db/migration/V3__reference.sql
backend/src/main/resources/db/migration/V4__pending_only.sql
backend/src/test/java/com/janaseva/auth/identity/IdentifiersTest.java
backend/src/test/java/com/janaseva/auth/identity/IdentityIT.java
docs/GURU-V3-STEP2-FULL.md
docs/identity-architecture.md
docs/identity-tables.md
docs/step-2-verification.md
```
