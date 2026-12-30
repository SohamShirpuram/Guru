# Pipeline A — Grievance Workflow (`Modules 2–12`)

1. **Intake / Conversation (`ConversationService`):** Citizen or eligible guest chooses `GURU_PREPARES` or `MANUAL`. Redis caches temporary context; PostgreSQL stores durable conversation & messages.
2. **Draft & Explicit Confirmation (`DraftService`):** Edits increment `version` and clear `confirmed_version`. Submission requires `status = CONFIRMED` and `confirmed_version == version`. Escalation from `MINOR` to `MAJOR` blocks `GUEST` and requires `CITIZEN` auth.
3. **Submission (`GrievanceService`):** Idempotent via `IdempotencyService`; generates `JS-YYYY-XXXXXXXX` public reference; writes `grievance_history` and `transactional_outbox`.
4. **Severity & Routing (`SeverityService`, `RoutingService`):** Safety keywords enforce `MAJOR` floor; invalid/cross-municipality AI recommendations are rejected; deterministic department/section assignment.
5. **Area-Wise Queue (`QueueService`):** Enqueues into `lane_key = <municipalityId>:<wardId>:<departmentId>`. Only one ordinary complaint can be `ACTIVE_PROCESSING` per lane.
6. **Resolution & SLA (`ComplaintWorkflowService`, `SlaService`):** State machine enforces permitted transitions, releases queue on terminal states, supports pause/resume, and deduplicates SLA escalation.
