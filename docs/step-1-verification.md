# Jana Seva 3.0 · GURU V3 · Step 1

**COMPLETE AND VERIFIED** for the local foundation. No approval for Step 2 or public deployment is implied.

[Authoritative requirements](GURU-V3-STEP1-FULL.md) and [master copy](step-1-master-prompt.md) are identical, 14,148 bytes, SHA-256 292C145C0C5AAF92B17F19FE61E981C732F6A1E6ADE736E5FEADC051E0F50219. Get-Content -Raw, Get-FileHash and Select-String confirmed 13 stage headings, HF governance, Boot 4.x and final acceptance. This supersedes the previous incomplete reset. The earlier report is archived locally in .local/accept-30916/prior.md.

## Acceptance evidence

Windows PowerShell from C:\Projects\GURU, backend for wrapper commands. Commands exited 0 except explicit expected negatives. Fresh build and OSV logs are in .local/accept-30916. Reused evidence applies to unchanged runtime, Compose and Docker inputs to runtime packaging. The only Java edit extends the denied-route test. Earlier image and negative checks are in .local/recheck-16172. No fresh restart of shared services was needed.

| Stage | Status | Checks and evidence |
|---|---|---|
| A Environment | PASS | Get-Location, Get-PSDrive C (247943815168 free bytes), Get-Command java,mvn,docker and Docker WSL VHD inventory on C. Read/write/hash of master copy succeeded. Java 21.0.12.1, Maven 3.9.16, Git 2.54, Docker Desktop 4.103.0.249122, WSL 2 running. docker version, docker compose version, docker context show, docker info, docker volume ls, docker compose ps, docker run --pull never --rm hello-world. Engine 29.10.2, Compose 5.8.1, desktop-linux x86_64, 16 CPUs, 7966949376 bytes. |
| B Repository | PASS | git remote get-url origin, git status -sb, git rev-parse HEAD origin/main, git diff --check. vidhit79/jana-seva, feature/authentication-layer, both refs 8b03f19. README line-ending warning only. Existing uncommitted foundation preserved. No clone, history change, frontend, AI code or volume deletion. |
| C Framework | PASS | Central parent POM curl -fsS -m 10 returned HTTP 200. [Support, GA, Java and module decisions](architecture.md). Prior wrapper dependency:resolve test-compile org.basepom.maven:duplicate-finder-maven-plugin:2.0.1:check verify succeeded. Fresh clean verify compiled production and tests. CompatibilityTest 2/2. No AI runtime. |
| D Stores | PASS | docker compose config -q, ps, exec -T postgres postgres --version and exec -T redis redis-server --version. Healthy PostgreSQL 17.12 and Redis 7.4.12 on loopback 15432 and 6379. Named pg/cache volumes intact. Fresh psql runtime SELECT returned municipal_app, rolsuper false. Wrong password exit 2. redis-cli ping PONG, invalid REDISCLI_AUTH returned WRONGPASS/NOAUTH despite exit 0. Prior controlled persistence evidence below. |
| E Configuration | PASS | EnvironmentGuardTest 2/2, missing settings, mixed profiles and TLS override rejection. Prior docker run --rm --memory 512m --network none jana-step1:local exited 1 without settings as required. Real TLS and PORT checks in J. See [environment and deployment](setup.md). |
| F Flyway | PASS | Unmodified V1, schema privileges only. FoundationIT validated history, stable checksum, zero repeat migrations and expected invalid migration failure. Hibernate validate, no identity tables. Image restart reused existing database. |
| G Gateway | PASS | FoundationIT positive health and exact HTTPS preflight, CSP/HSTS, blocked origins, CSRF, absent default users, 401 anonymous and 403 authenticated denial across 18 paths including internal, inference, public, auth, guest, grievance, application, document, webhook and Actuator. |
| H AI and HF | PASS | [Design review](guru.md) covers both human decisions, separate audiences, scoped clients, callbacks, evidence, private retrieval, revocation and HF controls. git grep --no-index -ilE 'huggingface\|hf_token\|fastapi\|inference' -- backend/src/main returned 1 (no match). Dependency, source, JAR and route checks found no AI connection, forwarding, uploads or public inference. Isolated production startup needed no AI. Live provider, exports and model operations NOT APPLICABLE by scope. |
| I Logging | PASS | ErrorsTest and FoundationIT cover sanitised 400/500 and 401/403, minimal health, restricted metrics, MDC cleanup, UUID generation and propagation, CRLF replacement, synthetic bearer and exception suppression. Logback allowlists metadata. |
| J Image | PASS | Prior docker build --progress=plain -t jana-step1:local backend, pwsh -File infra/image-smoke.ps1 and python infra/production-smoke.py exited 0. docker image inspect reconfirmed 431747964 bytes, 10001:10001. Details below. |
| K Tests | PASS | .\\mvnw.cmd -B -ntp clean verify exit 0 in 45.651 s. Actual isolated postgres:17-alpine and redis:7-alpine startup in build.log. Counts below. |
| L Audit | PASS | pwsh -File backend/scan.ps1 returned 0 for 168 Maven dependencies. Gitleaks history returned 0. Raw candidate scan returned 1 for two reviewed false positives. Scoped repeat returned 0. Scope and residual risks below. |
| M Regression | PASS | Compared both specs, reviewed Git, README, setup, architecture, governance, config, migration, runtime, tests, container definitions and final scan. Both stores healthy after verification. No mandatory manual action. |

## Results and changes

Surefire XML shows CompatibilityTest 2, EnvironmentGuardTest 2 and ErrorsTest 1. Failsafe XML shows FoundationIT 25. Discovered 30, executed 30, passed 30, failed 0, errors 0, skipped 0. Preserves the original 22, the later TLS test and adds seven route cases. JaCoCo XML reports 63/66 lines (95.45%), 30/38 branches (78.95%), 20/21 methods and 5/5 classes.

Updated README.md, docs/{setup,architecture,guru,step-1-master-prompt,step-1-verification}.md and backend/src/test/java/com/janaseva/FoundationIT.java. backend/src/main holds the unchanged gateway, environment guard, tracing, errors, bootstrap, profiles, logging and V1. Root Compose and local.ps1 plus infra contain local provisioning and smoke tests. Deferred packages are specified as boundaries without empty files.

Boot and Data JPA 4.2.1, Framework/MockMvc 7.1.1, Security 7.2.1, Hibernate ORM 7.4.18.Final, Validator 9.1.6.Final, pgJDBC 42.7.15, Lettuce 7.8.0.RELEASE, Flyway 12.11.0, Jackson 3.1.9, Micrometer 1.18.1, Jupiter 6.1.3, Mockito 5.24.0, Testcontainers 2.0.5, Surefire/Failsafe 3.6.1 and JaCoCo 0.8.14. Managed Jupiter 6 supports Framework 7.

## Reused service and image evidence

Earlier docker compose restart -t 10 and docker compose up --wait --wait-timeout 60 preserved SQL probe value 42 and Redis SET step1_probe 42 EX 300, recovered with SELECT and GETDEL. PostgreSQL persistence repeated after SCRAM change. Disposable probes removed. Runtime SELECT on Flyway history and CREATE TABLE in foundation each failed with permission denied (1).

Java 21 non-root image, allowlisted context and jar tf inventory, no private material or models. Development PORT 9090, 249.7 MiB idle, health UP after restart, internal 401. Production profile used an internal Docker network, disposable TLS endpoints, no external AI or cloud settings. UP, 333.4 MiB sample, cgroup peak 482955264 bytes (460.6 MiB) under 512 MiB. Graceful SIGTERM 143, OOMKilled false. Startup is not a capacity test.

## Security review

- Critical/high unresolved findings: none confirmed in scope. TLS override checks, SCRAM, default denial and isolated negative tests passed.
- Medium operational risk: about 51 MiB peak headroom in the observed run. Rehearse realistic concurrency and provider quotas before a demo.
- Low: trusted operators can inspect local container settings. Protect migration credentials and consider a dedicated migration job before deployment.
- Informational: docker run --rm --network none with zricethezav/gitleaks:latest and read-only /src ran git --redact --no-banner --log-opts=--all /src (nine commits) and dir --redact --no-banner /src on a fresh git ls-files -co --exclude-standard copy. The raw scan flagged generic-api-key on line 33 in both identical master files. Verbose redacted output located the prose immediately before “routes rejected”. Reviewed both as false positives. Repeated with --gitleaks-ignore-path /reviewed for only those two path/rule/line fingerprints in a temporary scan file. No repository-wide suppression or actual secrets. Ignored .env excluded. OSV batch scan covered resolved Maven coordinates including tests, not plugins or OS packages. No known matches is not a guarantee of absence.

