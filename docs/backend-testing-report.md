# Business Backend Testing & Coverage Report (`Module 19`)

- **Command:** `.\mvnw.cmd -B -ntp clean verify` (from `C:\Projects\GURU\backend`)
- **Result:** Exit `0` (`02:21 min`)
- **Test Counts:**
  - **Surefire (Unit):** 20 passed, 0 failed, 0 errors, 0 skipped
  - **Failsafe (Integration, PostgreSQL 17 & Redis 7 Testcontainers):** 78 passed, 0 failed, 0 errors, 0 skipped
  - **Total:** **98 / 98 passed**
- **JaCoCo Coverage (`147` classes):**
  - **Lines:** `1,849 / 2,123` (`87.09%`)
  - **Branches:** `769 / 1,196` (`64.30%`)
  - **Methods:** `401 / 437` (`91.76%`)
  - **Classes:** `141 / 147` (`95.92%`)
- **Security Scans:** OSV (`175` Maven deps, `0` hits); Gitleaks (`backend/src`, `448.91 KB`, `0` leaks).
