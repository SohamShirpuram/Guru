# JANA SEVA 3.0 — GURU V3
# COMPLETE BUSINESS BACKEND MASTER IMPLEMENTATION SPECIFICATION

## 1. DEVELOPER AUTHORIZATION

You are authorized to implement all 20 business backend modules defined in this specification.
Execute the modules sequentially without requesting approval after every successful module.
Perform mandatory stage-based verification after each module.
Automatically proceed to the next module only when the current module passes its mandatory verification requirements.

Stop when:
- A mandatory security requirement cannot be satisfied.
- A required architectural decision cannot safely be inferred.
- A destructive operation would be necessary.
- Manual account creation or credentials are required for the current mandatory scope.
- Infrastructure becomes unavailable.
- A mandatory test remains failing.
- All 20 modules have been implemented and verified.

Do not stop merely because the trained AI model is unavailable. Use the approved mock integration strategy.

## 2. PROJECT CONTEXT

Project: Jana Seva 3.0 | AI system: GURU V3 | Workspace: C:\Projects\GURU | Repository: vidhit79/jana-seva | Branch: feature/authentication-layer.
Stack: Java 21, Spring Boot 4.2.1, Spring Security, Spring Data JPA, PostgreSQL 17, Redis 7, Flyway, Maven, Docker, Docker Compose, JUnit 5, Mockito, Testcontainers, Spring Security Test, OpenAPI, Python FastAPI (separate AI service), React/Vite (separate frontend).
Planned cloud architecture: Netlify frontend, Render Spring Boot backend, Managed PostgreSQL, Upstash Redis, separately hosted FastAPI inference service, Private Hugging Face model/dataset repositories, Private document object storage.

## 3. EXISTING AUTHENTICATION IMPLEMENTATION

Authentication Steps 1–5 are verified complete (`V1`–`V7`, 88/88 tests passing); Steps 6–16 are not yet implemented. Preserve all working authentication components. Do not duplicate identity tables, security services, account management, roles or permissions. Keep dependent production endpoints disabled or inaccessible until auth is complete.

## 4. STRICT WORKSPACE AND REPOSITORY RULES

Work exclusively in C:\Projects\GURU. Do not access G:. Preserve existing code, uncommitted changes, Git history, volumes, backups, Flyway migrations, frontend code, and AI code. No commits, pushes, merges, deployments, or paid provisioning. Use synthetic test data only.

## 5. MASTER SPECIFICATION AND PROGRESS TRACKING

Maintain: `docs/GURU-V3-BACKEND-MASTER.md`, `docs/backend-progress.md`, `docs/backend-verification.md`, `docs/backend-decisions.md`, `docs/backend-blockers.md`, `docs/backend-api-contracts.md`, `docs/backend-security-boundaries.md`, `docs/backend-resume-state.md`.

## 6. GLOBAL EXECUTION AND VERIFICATION PROTOCOL (Stages A–L)

- Stage A — Inspection
- Stage B — Design
- Stage C — Implementation (additive Flyway migrations)
- Stage D — Compilation
- Stage E — Positive verification
- Stage F — Negative verification
- Stage G — Database verification (PostgreSQL 17 Testcontainers)
- Stage H — Security verification (RBAC/ABAC, ownership, jurisdiction, no IDOR/bypass)
- Stage I — Concurrency and reliability verification
- Stage J — Regression verification (full `clean verify` at Modules 1, 5, 8, 12, 15, 18, 19, 20)
- Stage K — Documentation
- Stage L — Acceptance (`COMPLETE AND VERIFIED`, `INCOMPLETE`, or `BLOCKED`)

## PART I — BUSINESS BACKEND IMPLEMENTATION

### MODULE 1 — BUSINESS BACKEND FOUNDATION
30 foundation capabilities: modular architecture, REST API versioning (`/api/v1`), central exception handling, request validation, standard API response contracts, DB transactions, pagination, filtering, sorting, controlled soft deletion, optimistic locking, idempotency, correlation IDs, background processing, transactional outbox, bounded retries, circuit breakers, timeout management, OpenAPI documentation, health monitoring, EN/MR/HI support, environment-specific config, feature flags, mock AI integration, network failure handling, auth/authz integration, automated testing, data privacy controls, graceful degradation, Flyway migration management.

### MODULE 2 — MUNICIPAL DEPARTMENT AND CATEGORY MASTER
Reuse existing municipalities, departments, subdepartments, wards, officer assignments. Configurable department responsibilities, categories, subcategories, category-to-department/section mappings, applicable wards, required fields, default severity rules, required evidence, guest eligibility, document requirements, SLA config, escalation policies, active/inactive categories, EN/MR/HI labels, versioned configuration. Synthetic dev reference data.

### MODULE 3 — CITIZEN COMPLAINT MANAGEMENT
Pipeline A grievance management: citizen creation, guest-eligible minor complaints, authenticated major complaints, text/voice transcript/manual intake, location, ward, category, description, evidence references, public tracking reference, timestamps, ownership, history, immutable internal UUIDs.

### MODULE 4 — GURU CHATBOT CONVERSATION MANAGEMENT
Independent conversation IDs, citizen/guest ownership, history, language (EN/MR/HI), text/voice input, structured complaint info, missing-info detection, clarification questions, expiration, recovery, AI correlation, manual fallback, two choices (GURU prepares vs manual). Persist important drafts in PostgreSQL; Redis for temporary context only.

### MODULE 5 — COMPLAINT DRAFT AND CITIZEN CONFIRMATION
Draft creation, editing, autosave, retrieval, ownership, AI suggestions, manual creation, versioning, validation, explicit citizen confirmation bound to exact draft version, final idempotent submission, expiration policy, minor->major escalation requiring auth, permitted post-submission edits (preserve versions, reassess severity/routing, rejoin end of queue, preserve tracking ref, audit history).

### MODULE 6 — SEVERITY AND PRIORITY MANAGEMENT
Configurable severity (`MINOR`, `MODERATE`, `MAJOR`, `CRITICAL`), backend validation against category/safety/evidence/location/policies, priority calculation, officer override with mandatory reason, severity history, sensitive-case flags, critical-case escalation, emergency guidance. AI cannot reduce mandatory safety classification without human review.

### MODULE 7 — DEPARTMENT ROUTING ENGINE
Deterministic backend routing (municipality, ward, category, subcategory, severity, department/section config, AI recommendation). Automatic recommendation, backend validation, section assignment, ward jurisdiction, unclassified/pending review, authorized reassignment with reasons, routing history, inactive department handling.

### MODULE 8 — AREA-WISE COMPLAINT QUEUE
Authoritative PostgreSQL-backed queues: municipality/ward/department lanes, unique queue entry ID, ordering, position, timestamps, active processing state, history, concurrent submissions, duplicate entry prevention, authorized removal, restart recovery. Sequential processing invariant per lane (only 1 active ordinary complaint in processing per lane until terminal/release state; independent lanes concurrent). Transactional DB locking. Redis non-authoritative cache only. Concurrency tests (10–50 ops).

### MODULE 9 — DUPLICATE AND SPAM DETECTION
Exact duplicate detection, repeated submission detection, configurable text normalization, category/location similarity, time-window comparison, AI similarity contract, duplicate/spam candidate flags, human review, authorized duplicate linking, authorized queue removal with mandatory reasons, soft deletion/archival, audit history.

### MODULE 10 — OFFICER COMPLAINT MANAGEMENT
Assigned & scoped departmental listing, details, acceptance, work assignment, officer/internal notes vs citizen-visible updates, evidence refs, authorized reassignment, escalation, resolution requests. Strict RBAC/ABAC municipality/department/section/ward isolation.

### MODULE 11 — COMPLAINT STATUS AND RESOLUTION
Centralized state machine (`DRAFT`, `AWAITING_CONFIRMATION`, `AWAITING_AUTHENTICATION`, `SUBMITTED`, `PENDING_ROUTING`, `QUEUED`, `ASSIGNED`, `IN_PROGRESS`, `AWAITING_INFORMATION`, `RESOLUTION_PENDING_REVIEW`, `RESOLVED`, `REJECTED`, `DUPLICATE`, `CANCELLED`, `REOPENED`). Explicit permitted transitions, actor authorization, reasons, status history, resolution notes/evidence, reopening policy, queue release rules.

### MODULE 12 — SLA AND ESTIMATED RESOLUTION TIME
Configurable category/severity/department SLA, working hours, holiday calendar, SLA start/pause/resume, breach detection, escalation events (deduplicated), estimated resolution time with uncertainty indication, historical stats (no fabricated data).

## PART II — MUNICIPAL APPLICATION PIPELINE

### MODULE 13 — MUNICIPAL APPLICATION MANAGEMENT
Pipeline B: configurable municipal service types (birth/death certificates, permits, property, etc.), required fields/documents, authenticated citizen applications (no guest access), drafts, confirmation, submission, reference numbers, routing, assignment, status history, info requests, approval/rejection foundations. Distinct permissions from Pipeline A.

### MODULE 14 — DOCUMENT UPLOAD AND SECURE STORAGE
Storage abstraction (protected local dev storage + future cloud object storage), PostgreSQL metadata, no large binaries in Redis, no ephemeral prod FS. Document UUID, owner, association, type, original filename, safe storage ID, MIME/file-signature validation, size limits, upload/quarantine/verification status, SHA-256 content digest, access history, retention, path traversal/executable/bomb protection, malware-scanner interface (fail closed in prod if unavailable).

### MODULE 15 — DOCUMENT VERIFICATION WORKFLOW
Required document validation, missing-doc detection, OCR & extraction contracts, consistency checks, AI verification recommendations, human review, verification history, replacement requests, authorized approval/rejection with mandatory reasons, sensitive access audit. AI cannot issue legally authoritative approval.

## PART III — AI INTEGRATION AND SUPPORTING SERVICES

### MODULE 16 — GURU V3 AI INTEGRATION GATEWAY
Typed contracts for all 15 AI capabilities, `MOCK` / `LIVE` / `DISABLED` modes, configurable base URL, correlation IDs, size limits, strict JSON schema validation, timeouts, bounded retries, circuit breakers, deduplication, model version metadata, provenance, prompt injection boundary protection, sensitive data minimization, machine auth contract, WireMock tests, FastAPI handoff doc.

### MODULE 17 — NOTIFICATIONS AND CITIZEN TRACKING
In-app notifications, records, preferences, lifecycle notifications (complaint/application submit, status, reassignment, info request, resolution, SLA escalation), delivery status, retry scheduling, deduplication, citizen tracking APIs, Email/SMS/WhatsApp interfaces (reuse OTP infra cleanly), unguessable guest tracking credential.

### MODULE 18 — ADMINISTRATIVE DASHBOARD APIS
Scoped analytics APIs from real persisted records: totals, pending, resolved, department/ward/category/severity counts, queue lengths, avg resolution time, SLA breaches, officer workload, duplicates, applications, AI stats, notification stats. Date-range filters, pagination, sorting, export contracts, municipality/department authorization.

## PART IV — COMPLETE VERIFICATION AND DEPLOYMENT PREPARATION

### MODULE 19 — BACKEND TESTING, SECURITY AND PERFORMANCE
Comprehensive unit, repository, Postgres 17/Redis 7 Testcontainers, Security, MockMvc, AI simulation, concurrency (10–50 ops), outage, restart, security review, OSV/Gitleaks scans, latency/memory/512MB target measurements.

### MODULE 20 — CLOUD DEPLOYMENT AND INTEGRATION READINESS
Production Dockerfile, non-root, env docs, Postgres/Redis TLS, secret injection, persistent JWT keys, health/actuator, graceful shutdown, connection pools, bounded workers, CORS/CSRF/Netlify proxy, backup/restore/rollback, 3-day hackathon runbook, local Docker verification.
