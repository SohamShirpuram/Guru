# Secret Scan Report (Gitleaks)

## 1. Source Scan (`backend/src`)
- **Result:** `PASS` — `601.13 KB` scanned in `508ms`, **0 leaks found** (no exposed passwords, API keys, private keys, or tokens).

## 2. Full-Workspace Scan Observations
- Earlier full-directory scan of `C:\Projects\GURU` flagged only:
  - `.env` (`.gitignore`d local-only file, never tracked or staged)
  - `.local/...` (`.gitignore`d scratch/verification artifacts, never tracked or staged)
  - Two prose false positives in `docs/GURU-V3-STEP1-FULL.md:33` and `docs/step-1-master-prompt.md:33`.

## 3. Git History Scan
- **Local Status:** `BLOCKED` while `com.docker.service` is stopped during host `Docker Desktop Installer` run.
- **CI Enforcement:** `.github/workflows/security.yml` `secret-scan` job runs `gitleaks/gitleaks-action@ff98106e4c7b2bc287b24eaf42907196329070c7` (`v2.3.9`) with `fetch-depth: 0` on `SohamShirpuram/Guru`.
