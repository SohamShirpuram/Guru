# Container Security Report

## 1. Dockerfile Hardening ([Dockerfile](file:///C:/Projects/GURU/backend/Dockerfile))
- Multi-stage build (`maven:3.9-eclipse-temurin-21` -> `eclipse-temurin:21-jre-alpine`).
- Non-root runtime user `USER 10001:10001` (`uid=10001 gid=10001`).
- Conservative JVM sizing for 512 MiB Render Free: `-XX:MaxRAMPercentage=48 -XX:ActiveProcessorCount=2 -Duser.timezone=UTC`.
- Default profile `SPRING_PROFILES_ACTIVE=prod`; strict `.dockerignore` allowlist.

## 2. Production Smoke Verification (`jana-final:verify`)
- **Verified Run (`infra/image-smoke.ps1 -ImageName jana-final:verify -Mode prod`):**
  - `ImageSize=455154087`, `User=10001:10001`
  - `UP uid=10001 gid=10001 groups=10001 331MiB / 512MiB`
  - `Peak bytes 382877696` (~`365.1 MiB`)
  - Graceful SIGTERM exit `143`, `OOMKilled=false`

## 3. Trivy Image Scan
- Configured in `.github/workflows/security.yml` (`aquasecurity/trivy-action@ed142fd0673e97e23eac54620cfb913e5ce36c25`, `v0.36.0`) and `infra/security-verify.ps1 -Stage Trivy` (`aquasec/trivy:0.61.0`).
