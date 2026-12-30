# Container Security Report

## 1. Dockerfile Hardening ([Dockerfile](file:///C:/Projects/GURU/backend/Dockerfile))
- Multi-stage build (`maven:3.9-eclipse-temurin-21` -> `eclipse-temurin:21-jre-alpine`).
- Added `RUN apk upgrade --no-cache` to patch Alpine OS packages (`busybox`, `openssl`/`libssl3`/`libcrypto3`, `sqlite-libs`, `musl`, `zlib`).
- Non-root runtime user `USER 10001:10001`; JVM flags `-XX:MaxRAMPercentage=48 -XX:ActiveProcessorCount=2 -Duser.timezone=UTC`.

## 2. Trivy Image Scan (`aquasec/trivy:0.61.0`)
- **Before `apk upgrade` (`jana-final:verify`, `alpine 3.24.4`, `73` packages):** `0 CRITICAL`, `19 HIGH`, `22 MEDIUM`, `13 LOW`, `0` secrets.
- **After `apk upgrade --no-cache` (`jana-final:verify`):** **0 OS vulnerabilities** (`CRITICAL: 0, HIGH: 0, MEDIUM: 0, LOW: 0`), **0 secrets**.
- **Java Dependencies:** Covered by OSV (`176` dependencies, `0` vulnerabilities) and CI `trivy-image-scan` job in [security.yml](file:///C:/Projects/GURU/.github/workflows/security.yml).
