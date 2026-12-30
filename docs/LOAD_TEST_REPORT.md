# Load Test Report (k6 — 512 MiB Production Container)

## 1. Test Environment
- **Target:** Isolated `jana-final:verify` (`SPRING_PROFILES_ACTIVE=prod`, `--memory 512m`) connected to TLS PostgreSQL 17 and TLS Redis 7.
- **Tool:** `grafana/k6:latest` (`10s` per concurrency tier) exercising `GET /actuator/health` (`200`), `GET /api/v1/grievances` (`401`), and `POST /api/v1/auth/citizen/login` (`4xx`).

## 2. Observed Results
| Concurrent VUs | Total Requests | Throughput (req/s) | Avg (ms) | p50 (ms) | p95 (ms) | Max (ms) | Failed Checks |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 1 | 5,247 | 524.58 | 1.78 | 1.08 | 4.56 | 38.39 | 0 |
| 10 | 52,659 | 5,264.03 | 1.78 | 1.04 | 4.09 | 173.56 | 0 |
| 25 | 80,766 | 8,073.25 | 2.96 | 1.94 | 7.95 | 20.25 | 0 |
| 50 | 109,659 | 10,959.43 | 4.41 | 3.09 | 11.42 | 208.76 | 0 |

## 3. Container Resource Observations
- **Post-50-VU Memory:** `482.3MiB / 512MiB` (`CPU=0.16%`)
- **Cgroup Peak Memory:** `536,870,912` bytes (reached 512 MiB ceiling under 50-VU burst)
- **OOMKilled:** `false` (`0` container restarts)
- **Caveat:** Local Docker Desktop measurements do not guarantee identical CPU/memory behavior on Render Free shared infrastructure.
