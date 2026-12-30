# Final Security Verification Report

## 1. Consolidated Verification Results
- **Maven `.\mvnw.cmd -B -ntp clean verify`:** **112 / 112 passing** (`26` Surefire unit + `86` Failsafe integration, `0` failures, `0` errors, `0` skipped, `BUILD SUCCESS`).
- **JaCoCo (`184` classes):** Line `2661/3209` (`82.92%`), Branch `1045/1704` (`61.33%`), Instruction `83.15%`, Method `85.37%`.
- **OSV (`backend/scan.ps1`):** `176` unique Maven coordinates checked, **0** vulnerabilities.
- **Gitleaks (`zricethezav/gitleaks:v8.24.2`):** `0` leaks in `backend/src`; `0` real secrets in Git history (`2` prose false positives in `docs/`).
- **Semgrep (`semgrep/semgrep:1.116.0`):** `165` files scanned with `118` rules (`p/java`, `p/secrets`, `p/dockerfile`), **0** findings; `semgrep-sast` job added to [security.yml](file:///C:/Projects/GURU/.github/workflows/security.yml).
- **Trivy Docker Image (`aquasec/trivy:0.61.0` on patched `jana-final:verify`):** **0** Alpine OS vulnerabilities (`73` packages after `apk upgrade --no-cache`), **0** secrets; `trivy-image-scan` job added to [security.yml](file:///C:/Projects/GURU/.github/workflows/security.yml).
- **k6 Live HTTP Load Test (512 MiB container):** `1` VU (`524.58 rps`, p95 `4.56ms`), `10` VUs (`5,264.03 rps`, p95 `4.09ms`), `25` VUs (`8,073.25 rps`, p95 `7.95ms`), `50` VUs (`10,959.43 rps`, p95 `11.42ms`); `0` failed checks across `248,331` requests; `482.3MiB / 512MiB` post-load, `536,870,912` bytes cgroup peak, `OOMKilled=false`.
- **Document Malware Protection:** `DocumentService.download()` blocks `QUARANTINED` documents (`403 DOCUMENT_QUARANTINED`); `ClamAvClient` (`zINSTREAM`) verified with EICAR + benign PDF in `ClamAvClientTest`.
- **OWASP ZAP:** `BLOCKED / INCOMPLETE` locally (`ghcr.io/zaproxy/zaproxy:stable` pull stalled >16m).
