# Dependency Security Report

## 1. Automated Scanning Tooling
- **Local OSV Scanner (`backend/scan.ps1`):** Queries `api.osv.dev` for all Maven dependencies resolved in `backend/pom.xml`.
- **Gitleaks (Docker `zricethezav/gitleaks:latest`):** Scans `backend/src` for hardcoded secrets.
- **GitHub Actions CI (`.github/workflows/security.yml`):** Runs `mvnw clean verify`, CycloneDX SBOM (`makeAggregateBom` -> `backend/target/bom.json`), Gitleaks, and Trivy filesystem scan (`CRITICAL,HIGH`, `ignore-unfixed: true`) with pinned action commit SHAs.

## 2. Local Environment Tooling Notes
- `docker` and PowerShell 5.1 (`powershell`) are installed locally.
- `pwsh`, `trivy`, `semgrep`, and `osv-scanner` CLIs are **not** installed on local `PATH`; OSV scanning runs via `backend/scan.ps1` and Trivy runs in GitHub Actions CI.
- Previously reported Bouncy Castle advisories were resolved by upgrading `bcprov-jdk18on` to `1.85` (0 vulnerabilities in OSV scan).
