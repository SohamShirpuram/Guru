# Final Security Verification Report

## 1. Consolidated Verification Results
- **Maven `.\mvnw.cmd -B -ntp clean verify`:** **114 / 114 passing** (`26` Surefire unit + `88` Failsafe integration including `ConventionalSearchAndGatewayIT` with `pgvector/pgvector:pg17` and `-Duser.timezone=UTC`, `0` failures, `0` errors, `0` skipped, `BUILD SUCCESS`).
- **JaCoCo (`188` classes):** Line `2868/3460` (**82.89%**), Branch `1130/1834` (**61.61%**), Instruction `19471/23447` (**83.04%**), Method `549/641` (**85.65%**), Class `168/188` (**89.36%**).
- **CycloneDX SBOM (`2.9.3`):** **128** components written to `backend/target/bom.json` (`343,282` bytes) and `backend/target/bom.xml` (`306,254` bytes).
- **OSV (`backend/scan.ps1`):** `176` unique Maven dependencies checked, **0** vulnerabilities.
- **Gitleaks (`zricethezav/gitleaks:v8.24.2`):** `0` leaks in `backend/src` (`655.08 KB`); full Git history (`14` commits): `2` prose false positives (`docs/step-1-master-prompt.md:33`, `docs/GURU-V3-STEP1-FULL.md:33`); full working tree: flagged untracked local `.env` (gitignored & excluded from Docker) and `.local/tmp_zuvtjrz` test TLS key (gitignored) — rotate `.env` credentials before production.
- **Semgrep (`semgrep/semgrep:1.116.0`):** `144` tracked files scanned with `104` rules (`p/java`, `p/secrets`, `p/dockerfile`), **0** findings; `semgrep-sast` job configured in [security.yml](file:///C:/Projects/GURU/.github/workflows/security.yml).
- **Actionlint (`rhysd/actionlint:1.7.7`):** `.github/workflows/security.yml` validated with exit code **0**.
- **Trivy Filesystem (`aquasec/trivy:0.61.0` on `backend/`):** **0** vulnerabilities (`pom.xml`), **0** misconfigurations (`Dockerfile`), **0** secrets.
- **512 MiB Production Docker Smoke (`infra/image-smoke.ps1` on `jana-final:verify` + `pgvector/pgvector:pg17`):** `UP uid=10001`, `333.4MiB / 512MiB`, peak `470,573,056` bytes, `OOMKilled=false`.
- **k6 Live HTTP Load Test (512 MiB container, historical):** `1` VU (`524.58 rps`, p95 `4.56ms`), `10` VUs (`5,264.03 rps`, p95 `4.09ms`), `25` VUs (`8,073.25 rps`, p95 `7.95ms`), `50` VUs (`10,959.43 rps`, p95 `11.42ms`); `0` failed checks across `248,331` requests; `OOMKilled=false`.
- **Document Malware Protection:** `DocumentService.download()` blocks `QUARANTINED` documents (`403 DOCUMENT_QUARANTINED`); `ClamAvClient` (`zINSTREAM`) verified with EICAR + benign PDF in `ClamAvClientTest`.
- **OWASP ZAP:** `BLOCKED` locally (`ghcr.io/zaproxy/zaproxy:stable` and `zaproxy/zap-stable` pulls stalled locally; tracked in `EXC-005`).
