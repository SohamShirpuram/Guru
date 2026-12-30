# Step 3 authorization contract

## Trust boundary

Spring Security permits only GET /actuator/health. There is no production authentication mechanism, actor factory, business controller or request-to-actor binding. Internal Java code is a trust boundary. Keep authentication adapters in the controlled RBAC module and never deserialize Actor or PipelinePolicy.Resource from an HTTP request. Only accept an authenticated SecurityContext with the internal immutable Actor type. Unknown principals, anonymous users, guests and machine tokens cannot exercise human grants.

Actor carries UUID, kind, status snapshot, credential version, assurance, optional future session UUID, optional service UUID and audience, immutable authorities and role/jurisdiction bindings. Human role and authority snapshots are informational. Even a snapshot claiming SUPER_ADMIN cannot grant access. Future verified JWT integration must validate signature, algorithm, issuer, audience, expiry, purpose and revocation, then resolve the identity and MFA assurance server-side. Bind session ID and credential version to live session state. No session store, immediate session revocation service or JWT processing exists yet. Use separate issuers or trust configurations for machines. Do not forward human credentials.

## Human permission matrix

The following rows are upper bounds. V5 creates permission definitions and narrow machine column grants. V3 and V5 together give six permission identifiers. No user, service, role assignment or role-permission mapping is seeded. An authorized provisioner must separately approve each database mapping. Selectors are typed Action values. Unlisted combinations deny even if a wider database mapping exists.

| Role | Action and database permission | Required target and jurisdiction |
|---|---|---|
| CITIZEN | READ_SELF / identity:read_self | Target equals authenticated user UUID. Basic or MFA. |
| OFFICER | WORK_ASSIGNED / identity:work_assigned | Own exact officer assignment referenced by this grant. |
| SECTION_HEAD | READ_SCOPE / identity:read_scope, MANAGE_OFFICER / identity:manage_officer | Same municipality, department and section. No department-level targets. |
| DEPARTMENT_HEAD | READ_SCOPE, MANAGE_OFFICER | Same municipality and department, including its sections by explicit policy. |
| MUNICIPAL_ADMIN | READ_SCOPE, MANAGE_OFFICER | Explicitly assigned municipality only. |
| SECURITY_ADMIN | REVIEW_SECURITY / identity:review_security | Security review of an assignment in the assigned municipality. No business decisions. |
| SUPER_ADMIN | REVIEW_GLOBAL / identity:review_global | Dedicated global policy review with no resource argument. No implied directory access. |

All privileged rows require MFA and ACTIVE state. Management excludes one's own records. A non-null grant ward must equal the target ward, so ward-specific managers cannot operate on broader unwarded targets. Null ward means the complete validated organizational unit per Step 2. No absent unit implies global authority. The target is always an officer assignment UUID for operational rows. Management checks cover that assignment alone, never an officer's entire account or other assignments. No management operations implemented. COLLECTOR, AI_OPERATOR and AI_REVIEWER remain absent and unapproved.

## Execution and repository boundary

1. Spring's pre-authorization method interceptor calls Access for Directory.search and Directory.require. No internal calls depend on self-invocation. Both method bodies recheck so direct invocation cannot bypass policy. No production HTTP mapping is added.
2. PolicyStore is an internal JDBC query repository over the existing foundation relations. It uses parameterized SQL for a single statement snapshot including ACTIVE user, credential version, role, exact permission, assignment and target. It checks each complete binding independently. No Redis grants, role prefix shortcuts or administrative wildcard. Storage errors deny. The restricted runtime role can read policy attributes but not credential digests.
3. Directory.search returns assignment UUIDs and a total for one authorized uppercase code prefix and scope. Page size 1–100, nonnegative offset, stable UUID order. SQL applies authorization before counting, limiting or offsetting. Empty and out-of-range pages do not disclose global totals. Use Directory from other modules. Raw persistence repositories and the database connection are trusted infrastructure, not a user-facing API.
4. PostgreSQL READ COMMITTED observes revocation at the next statement after commit. No guarantee is made for already returned rows or long-running repeatable-read snapshots. Future writes must authorize against the exact affected resource within the write transaction with suitable locking or conditional DML. A prior successful check alone cannot authorize a later write.
5. Decision events are in-process Spring events with UUIDs, kind, fixed permission, target kind, optional target and matched jurisdiction, allow/deny, reason, UTC Instant and correlation UUID. HTTP denials use a fixed route category, never raw URLs or headers. No jurisdiction on inaccessible resources or aggregate lists. Preflight and execution may emit separate decisions. Event reasons are internal. Public failures remain 401/403. A durable append-only sink, retention policy and access controls are future work.

## Machine and pipeline contracts

A SERVICE must identify itself, have machine assurance and no human roles, and present the expected audience and requested authority. Check active state, version, exact database audience and per-service grant on every decision. The caller selects the expected destination from trusted operation configuration. GURU_API supports ai:grievance:analyze, ai:grievance:classify, ai:grievance:summarize, ai:document:ocr, ai:document:extract, ai:document:check, ai:speech:transcribe, ai:knowledge:retrieve and ai:workflow:assess. JANA_CALLBACK permits only ai:result:return. Database scope constraints and the Java allowlist both apply. No GURU access to PostgreSQL, Redis, human decisions, credentials, queues or unrestricted document retrieval. No tokens issued.

PipelinePolicy.eligible is a necessary condition only. Future adapters must load owner, assignment, sensitivity, confirmation and pipeline from bound authoritative records and validate resources against case IDs. Never use AI output as authority. A minor grievance requires ownership and confirmation, including future verified temporary guest ownership. Major grievances require a human citizen. Documents require a human owner. Sensitive resources require MFA. Human review requires a distinct assigned MFA human, plus a separately checked live officer assignment and jurisdiction. Official approval and rejection deny until explicit permissions exist. Require live READ_SELF or WORK_ASSIGNED as applicable plus future business permission, ownership, session checks and sensitive document audit. No guest authentication or business operations are available.

DATASET_READ, DATASET_EXPORT, MODEL_READ and MODEL_PROMOTE are distinct reserved policy inputs. All deny today, including for administrators. See [GURU governance](guru.md) for independent appointment, review, minimization and revocation. No exports, external model calls, HF credentials or training dependency.
