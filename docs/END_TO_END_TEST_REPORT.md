# End-to-End Test Report

## 1. Automated Backend Integration Suite (`.\mvnw.cmd -B -ntp clean verify`)
- **Surefire (Unit Tests):** `24` run, `0` failures, `0` errors, `0` skipped.
- **Failsafe (Integration Tests, Testcontainers PostgreSQL 17 + Redis 7):** `86` run, `0` failures, `0` errors, `0` skipped.
- **Total:** **110 / 110 passing** (`BUILD SUCCESS`).
- **JaCoCo (`183` classes):** Line `82.84%` (`2631/3176`), Branch `61.3%` (`1036/1690`).

## 2. Live Browser / Frontend & External AI E2E
- **Status:** `BLOCKED` / Pending — Netlify frontend deployment and GURU V3 AI inference endpoint are managed separately and not yet live.
- **Fallback Verified:** Manual grievance intake, drafts, severity/routing, sequential area-wise queues, duplicate detection, and document metadata workflows are verified in backend integration tests without AI.
