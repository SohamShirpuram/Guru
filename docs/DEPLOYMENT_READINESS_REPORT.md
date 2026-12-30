# Deployment Readiness Report

## Classification: CONDITIONALLY READY

## Verified Evidence
- `.\mvnw.cmd -B -ntp clean verify`: **114 / 114** passing (`26` unit + `88` integration including `ConventionalSearchAndGatewayIT` with `pgvector/pgvector:pg17`), `188` classes analyzed by JaCoCo (`82.89%` line, `61.61%` branch).
- CycloneDX SBOM: `128` components (`bom.json` / `bom.xml`).
- `backend/scan.ps1`: `176` unique Maven dependencies checked, **0** OSV vulnerabilities.
- Semgrep (`semgrep/semgrep:1.116.0`): `144` tracked files, `104` rules, **0** findings.
- Gitleaks (`zricethezav/gitleaks:v8.24.2`): `0` leaks in `backend/src`.
- Trivy Filesystem (`aquasec/trivy:0.61.0`): `0` vulns, `0` misconfigs, `0` secrets.
- Actionlint (`rhysd/actionlint:1.7.7`): `.github/workflows/security.yml` exit **0**.
- Production 512 MiB Docker Smoke (`jana-final:verify` on `pgvector/pgvector:pg17`): `UP uid=10001`, `333.4MiB / 512MiB`, peak `470,573,056` bytes, `OOMKilled=false`.
- k6 512 MiB Load Test (`1`, `10`, `25`, `50` VUs, historical): `248,331` requests, `0` failed checks, `OOMKilled=false`.
- `ClamAvClient` + `DocumentService`: Quarantine download blocking + EICAR detection verified; `CLAMAV_ENABLED=false` default.

## Remaining Blockers & Manual Owner Actions
1. **OWASP ZAP (`EXC-005`):** Local `ghcr.io/zaproxy/zaproxy:stable` and `zaproxy/zap-stable` pulls stalled; not yet executed.
2. **Git Commit/Push:** Local workspace changes (`feature/authentication-layer`) await owner approval before committing, pushing, or merging to `main`.
3. **Cloud Provisioning:** Enable `pg_trgm` and `vector` extensions on Render PostgreSQL, create `municipal_app`, and set `sync: false` secrets in Render, Google Cloud, and Cloudflare dashboards.
