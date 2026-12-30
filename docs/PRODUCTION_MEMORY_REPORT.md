# Production Memory & Concurrency Report (512 MiB Render Target)

## 1. Container Memory Verification (`jana-final:verify`, `--memory 512m`)
- **JVM Flags:** `-XX:MaxRAMPercentage=48 -XX:ActiveProcessorCount=2 -Duser.timezone=UTC`
- **Observed Idle/Startup Memory:** `323.6MiB / 512MiB`
- **Observed Peak Memory:** `344,444,928` bytes (~`328.5 MiB`)
- **OOM Events:** `0` (`OOMKilled=false`, graceful SIGTERM exit `143`)

## 2. Concurrency Testing
- **Local Testcontainers Queue Concurrency (`PhaseQConcurrency50IT`):** **PASS** (50 concurrent operations verified in Maven Failsafe suite).
- **Live Container 1/10/25/50 HTTP Load Harness:** `BLOCKED` while `com.docker.service` is stopped during host `Docker Desktop Installer` execution.
- **Note:** Local Docker Desktop 512 MiB measurements do not guarantee identical CPU/memory behavior on Render Free shared infrastructure.
