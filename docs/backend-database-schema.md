# Jana Seva 3.0 — Business Backend Database Schema (`V8`–`V14`)

- **Auth Baseline (`V1`–`V7`):** 28 tables (`users`, `user_contacts`, `municipalities`, `departments`, `sub_departments`, `wards`, `officer_assignments`, `roles`, `permissions`, `user_sessions`, `otp_audit_events`, etc.).
- **Business Migrations (`V8`–`V14`):** 26 tables (Total: **54 tables** in `foundation` schema, all with `uuid` primary keys and `ON DELETE RESTRICT` foreign keys):
  - `V8__business_foundation.sql`: `idempotency_records`, `transactional_outbox`, `business_audit_events`.
  - `V9__category_master.sql`: `department_responsibilities`, `complaint_categories`, `category_wards`.
  - `V10__grievance_intake_and_drafts.sql`: `guru_conversations`, `guru_messages`, `complaint_drafts`, `grievances`, `grievance_history`.
  - `V11__severity_routing_queue.sql`: `severity_history`, `routing_history`, `complaint_queues` (`one_active_ordinary_per_lane` partial unique index).
  - `V12__workflow_duplicate_sla.sql`: `duplicate_flags`, `grievance_notes`, `sla_holidays`, `sla_records`.
  - `V13__applications_and_documents.sql`: `application_service_types`, `municipal_applications`, `application_history`, `documents`, `document_access_audit`, `document_verifications`.
  - `V14__ai_notifications_analytics.sql`: `ai_assessments`, `notifications`.
