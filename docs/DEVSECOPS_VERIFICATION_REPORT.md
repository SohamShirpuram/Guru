# DevSecOps Verification Report

## 1. Execution Summary
- **Workspace:** `C:\Projects\GURU` (`SohamShirpuram/Guru`)
- **Runner:** [security-verify.ps1](file:///C:/Projects/GURU/infra/security-verify.ps1) (PowerShell 5.1 compatible, 15 stages)
- **Maven Regression (`.\mvnw.cmd -B -ntp clean verify`):** **PASS** — `24` unit tests + `86` integration tests (`110 / 110` passing, `0` failures, `0` errors, `0` skipped, `BUILD SUCCESS`).
- **JaCoCo Coverage (`183` classes):** Line `2631/3176` (`82.84%`), Branch `1036/1690` (`61.3%`), Instruction `18031/21694` (`83.12%`), Method `523/613` (`85.32%`).
- **Gitleaks Repo (`zricethezav/gitleaks:v8.24.2` on `backend/src`):** **PASS** — `601.13 KB` scanned, `0` leaks.
- **Gitleaks History (`10` commits):** `0` real secrets; `2` prose false positives in `docs/GURU-V3-STEP1-FULL.md:33` and `docs/step-1-master-prompt.md:33`.
- **OSV Dependency Scan (`backend/scan.ps1`):** **PASS** — `176` unique Maven coordinates checked, `0` vulnerabilities.
- **Semgrep SAST (`semgrep/semgrep:1.116.0`):** **PASS** — `165` files scanned with `118` rules (`p/java`, `p/secrets`, `p/dockerfile`, `--metrics=off`), `0` findings.
- **CycloneDX SBOM (`cyclonedx-maven-plugin:2.9.1:makeAggregateBom`):** **PASS** — BOM v1.6 (`128` components).
- **Production 512 MiB Smoke (`jana-final:verify`, TLS Postgres 17 + TLS Redis 7):** **PASS** — `UP uid=10001`, `331MiB / 512MiB`, peak `382,877,696` bytes (~`365.1 MiB`), exit `143`, `OOMKilled=false`.
- **Actionlint (`rhysd/actionlint:1.7.7` on `.github/workflows/security.yml`):** **PASS** — exit `0`.
- **Not Yet Completed Locally:** Trivy image scan (downloading `975.91 MiB` `trivy-java-db`), live HTTP 1/10/25/50 load harness (`NOT RUN`), OWASP ZAP baseline scan (`NOT RUN`).
