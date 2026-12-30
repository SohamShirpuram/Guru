# Static Security Report (Semgrep & Actionlint)

## 1. GitHub Actions Workflow Validation (`actionlint`)
- **Target:** `.github/workflows/security.yml`
- **Tool:** `rhysd/actionlint:latest`
- **Result:** **PASS** (exit code `0`, zero syntax or schema errors).

## 2. Semgrep SAST (`infra/security-verify.ps1 -Stage Semgrep`)
- **Configured Rulesets:** `p/java`, `p/secrets`, `p/dockerfile` (`--metrics=off`, local Docker mount, no external code upload).
- **Local Status:** `BLOCKED` while `com.docker.service` is stopped during host `Docker Desktop Installer` run. Run `powershell -File infra/security-verify.ps1 -Stage Semgrep` after Docker Desktop restarts.
