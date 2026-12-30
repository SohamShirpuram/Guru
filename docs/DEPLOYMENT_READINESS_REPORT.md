# Deployment Readiness Report

## Classification: CONDITIONALLY READY

## Verified Evidence
- `.\mvnw.cmd -B -ntp clean verify`: **112 / 112** passing (`26` unit + `86` integration), `184` classes analyzed by JaCoCo (`82.92%` line, `61.33%` branch).
- `backend/scan.ps1`: `176` Maven dependencies checked, **0** OSV vulnerabilities.
- Semgrep (`semgrep/semgrep:1.116.0`): `165` files, `118` rules, **0** findings.
- Trivy OS Image Scan (`jana-final:verify` after `apk upgrade --no-cache`): **0** OS vulnerabilities, **0** secrets.
- k6 512 MiB Load Test (`1`, `10`, `25`, `50` VUs): `248,331` requests, `0` failed checks, `OOMKilled=false` (`482.3MiB / 512MiB` post-load, peak `536,870,912` bytes).
- `ClamAvClient` + `DocumentService`: Quarantine download blocking + EICAR detection verified; `CLAMAV_ENABLED=false` default.

## Remaining Blockers & Manual Owner Actions
1. **OWASP ZAP:** Local `ghcr.io/zaproxy/zaproxy:stable` pull stalled; not yet executed.
2. **Git Commit/Push:** Local changes (`Dockerfile`, `DocumentService.java`, `ClamAvClient.java`, `ClamAvClientTest.java`, `.github/workflows/security.yml`, `docs/`) await owner approval before committing/pushing.
3. **Cloud Provisioning:** Create `municipal_app` in Render PostgreSQL and set `sync: false` secrets in Render, Google Cloud, and Cloudflare dashboards.
