# Step 3 · Core authorization and RBAC

**COMPLETE AND VERIFIED** for the internal policy foundation.

[Specification](GURU-V3-STEP3-FULL.md) · [Principal, RBAC matrix, ABAC, repository and integration contracts](authorization.md)

C:\Projects\GURU, vidhit79/jana-seva, feature/authentication-layer. Approved Step 1 and Step 2 sources were already uncommitted. No branch switch, push, merge, deployment, frontend, AI team or Step 4 work. The specification matches the attachment (SHA-256 F3E89258FD70FE97B9ADE347065EF8EE26071D3F9DD13BEBBD88D367461583A4). All 13 headings present.

## Checkpoints

| Stage | Status | Verification |
|---|---|---|
| A | PASS | Checked Git, prior specifications, reports, governance, schema, repositories, Security, Docker and PostgreSQL history. Isolated baseline 47/47. Encrypted backup verified before local migration. V1–V4 succeeded on development startup. |
| B | PASS | principalInvariants, noHeaderAuthentication and untrustedAuthorityAndGuestCannotGrant reject missing IDs, inconsistent types, unauthenticated tokens, guest escalation, forged parameters/headers and authority-only identities. JAR inspection excludes test factories. |
| C | PASS | ownershipAndState covers ACTIVE, every ineligible state, changed credential version and missing account. databaseFailureDenies induces a PostgreSQL permission failure and receives UNAVAILABLE, never an allow. |
| D | PASS | Live role and permission joins with explicit upper bounds. grantsNeverMix, explicitAdministration, revoked binding and Step 2 invalid/proposed role constraints. No seeded mappings. |
| E | PASS | Valid own, assigned, municipal, department, section and ward targets. Cross-scope, absent, wrong UUID, missing MFA, sensitive access and combined unrelated assignments denied. Target geography comes from SQL. |
| F | PASS | realProxyAndRawCall verifies Spring AOP enforcement and direct-call checks. MockMvc, 401/403, health, CORS, CSRF, security headers, default denial and credential absence regressions. |
| G | PASS | Directory.search filters before count/page. Tests cover two distinct pages, empty offset, scoped prefix, unrelated UUIDs, ward mismatch, broader department and municipality counts, wildcard and oversized input rejection. |
| H | PASS | Officers restricted to own assignment. Scoped heads cannot manage themselves or unrelated units. Administrative review permissions are separate. Missing MFA and an inappropriate role mapping deny. |
| I | PASS | machineBoundaries runs under municipal_app. Correct inbound and outbound contexts pass. Missing token scope, missing DB grant, wrong audience, suspension, approval, rejection, secret access and human impersonation deny. Local digest SELECT rejected. |
| J | PASS | PipelinePolicyTest covers minor guest submission, major grievance confirmation, owner-only documents, sensitivity, authenticated human assignment and unconditional denial of official decisions and artifact actions. Live integration NOT APPLICABLE by scope. |
| K | PASS | Decision event tests verify correlation, metadata, denial codes, hidden unauthorized jurisdiction and no arbitrary permission text. See scans and review below. |
| L | PASS | Clean lifecycle, 63/63. PostgreSQL 17 and Redis 7 containers, concurrent committed permission revocation, Step 2 grant and contact contention, stale JPA update. |
| M | PASS | Reviewed git diff, git status and untracked candidates. No production authentication, data import or runtime AI dependency. Both local stores healthy. |

## Local changes and evidence

Commands run from the workspace root except wrapper commands in backend. Exit 0 unless specified. Raw local evidence in ignored .local. No credentials in this report.

- Get-Location, git remote get-url origin, git status -sb, git diff --check, git diff -- README.md and git ls-files -co --exclude-standard. Existing README line-ending warning. docker compose ps, docker compose exec -T redis redis-cli ping (PONG), psql via docker compose exec -T postgres against janaseva. Before migration only foundation.flyway_schema_history at V1. Loopback ports 15432 and 6379, Compose project jana-foundation. No database reset.
- pg_dump -h 127.0.0.1 -U postgres -d janaseva --no-comments through Compose to memory, encrypted with Windows DPAPI CurrentUser to .local/rbac-31188/v1.dpapi. Decryption round-trip matched. This is a database dump, not a cluster backup. No restore performed.
- After isolated V1 upgrade verification, dot-source local.ps1, PORT=18921, wrapper dependency:build-classpath -Dmdep.outputFile=target/cp.txt, java @target/local.args invoking com.janaseva.LocalSmoke with compiled test and main classes. This invokes the normal JanaSeva application with dev settings, validates SQL and Redis then closes the context. First startup applied V2–V4, second applied V5 after isolated tests. dev.log and dev5.log both show Local smoke PASS. Current checksums in order -964167677, 672465047, -1910653978, -1718106695, 123711894. V1–V4 files untouched. Zero users, six permission definitions and zero role mappings. Runtime lookup of service id/status/audience/version exit 0, secret_digest LIMIT 0 exit 1 as required.
- .\\mvnw.cmd -B -ntp clean verify at baseline (s3baseline.log 47 tests, 45.289 s), core integration (s3core.log 47 tests, 54.213 s) and final (s3final.log 63 tests, 59.727 s). Shared real-store tests exercise the interdependent stages together. .\\mvnw.cmd -B -ntp -Dit.test=AuthorizationIT verify first exited 1 (s3access.log). A retained MockMvc fixture session caused 403 rather than anonymous 401. Cleared the test security context without changing the expected result. Focused repeat exit 0, 11 unit and 12 integration. Final run includes additional guest and event assertions.
- Surefire XML 11 unit (IdentifiersTest 3, PipelinePolicyTest 3, CompatibilityTest 2, EnvironmentGuardTest 2, ErrorsTest 1). Failsafe XML 52 integration (IdentityIT 13, AuthorizationIT 13, FoundationIT 26). Discovered 63, executed 63, passed 63, failed 0, errors 0, skipped 0. JaCoCo XML 285/295 lines (96.61%), 214/267 branches (80.15%). jar tf backend/target/backend-1.0.0.jar contains production policy classes only under auth/rbac, no test login methods or fixtures.
- pwsh -File backend/scan.ps1 exit 0. OSV checked 168 Maven coordinates including tests, zero matches. No new dependencies. Containerized Gitleaks git --redact --no-banner --log-opts=--all /src exit 0, nine commits. Gitleaks dir --redact --no-banner -v /src scanned a read-only copy of tracked and nonignored candidate files. Raw exit 1 for only the two previously reviewed Step 1 route-prose fingerprints at line 33. Repeat with --gitleaks-ignore-path /reviewed limited to those two fingerprints exit 0. No confirmed leaks. No scanner coverage of ignored settings, OS packages or build plugins.

## Audit and decisions

No confirmed critical or high Step 3 issue remains. Horizontal and vertical escalation are limited by per-binding permission and scope, resource joins, assurance and separate audiences. Authorization uses PostgreSQL, never Redis cache. The concurrent test permits a first check on a worker thread, commits a deletion on another thread and denies the next worker check. Medium residual for future mutations: bind authorization and writes atomically to avoid changes after a read. Low: event delivery is synchronous and transient. Informational: no issue of real credentials, no durable audit sink, no hosted integration or live business authorization. No mandatory manual actions. Before activating a deployment, separately approve mappings, authentication adapters, assurance freshness and revocation. Only trusted internal code may use database infrastructure.

## Change inventory

Added docs/GURU-V3-STEP3-FULL.md, docs/authorization.md, docs/step-3-verification.md, backend/src/main/resources/db/migration/V5__authorization.sql, backend/src/main/java/com/janaseva/auth/rbac/{Access,Action,Actor,Decision,Directory,MachineScopes,PipelinePolicy,PolicyStore}.java and backend/src/test/java/com/janaseva/auth/rbac/{AuthorizationIT,PipelinePolicyTest}.java.

Modified README.md, backend/src/main/java/com/janaseva/{Errors,auth/security/Gateway}.java and backend/src/test/java/com/janaseva/{FoundationIT,auth/identity/IdentityIT}.java. The two existing tests now expect V5 while retaining the V1 checksum and prior assertions.
