# Area-Wise Complaint Queue Architecture (`Module 8`)

- **Lane Key:** `lane_key = <municipalityId>:<wardId>:<departmentId>`.
- **Authoritative Store:** `foundation.complaint_queues` in PostgreSQL 17.
- **Sequential Processing Invariant:** Enforced by both `pg_advisory_xact_lock` + `FOR UPDATE SKIP LOCKED` in `QueueService.claimNextOrdinary()` AND the PostgreSQL partial unique index:
  ```sql
  CREATE UNIQUE INDEX one_active_ordinary_per_lane
      ON foundation.complaint_queues(lane_key)
      WHERE queue_state = 'ACTIVE_PROCESSING' AND is_critical = false;
  ```
- **Critical Escalation & Concurrency:** `CRITICAL` complaints (`is_critical = true`) can escalate without violating the ordinary sequential invariant. Independent lanes run concurrently.
- **Redis Cache:** `queue:pos:<grievanceId>` is non-authoritative with 2-minute TTL; Redis outage does not affect queue correctness.
