# Local development

Use PowerShell 7.4+, Java 21, Git and Docker Desktop Linux containers with Compose. Start in the repository root on feature/authentication-layer. Use only a fresh database for this branch. Preserve the existing .env and its associated volumes across restarts.

~~~powershell
. ./local.ps1
docker compose config -q
docker compose up -d --wait --wait-timeout 90
docker compose ps
Set-Location backend
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
~~~

In another terminal use Invoke-RestMethod http://127.0.0.1:8080/actuator/health. Expect only status UP. Stop Java with Ctrl+C. Use docker compose stop at root to retain volumes. The tests need Docker access and image downloads. They start disposable containers and do not target Compose. Do not use a production Docker daemon or shared runner for these tests.

From the root after verification, with Compose running:

~~~powershell
pwsh -File backend/scan.ps1
docker build -t jana-step1:local backend
pwsh -File infra/image-smoke.ps1
~~~

OSV receives public dependency coordinates and versions only. The smoke script uses a dedicated temporary container, 512 MiB, loopback 18082 and dev overrides for local container DNS. The image defaults to prod.

## Configuration reference

local.ps1 creates .env only if absent with random local passwords. Use a private workstation directory, limit file access and never paste resolved Compose output. The file format accepts alphanumeric values only. Use a fresh shell with no competing JANA_ or SPRING_ overrides. The script loads app settings into the current process and leaves the bootstrap password to Compose. Close the shell afterwards. Changing .env alone cannot rotate persistent database roles. Coordinate ALTER ROLE with the database owner, update secrets privately and restart services without deleting volumes.

| Variable | Purpose |
| --- | --- |
| SPRING_PROFILES_ACTIVE | dev via script, test via isolated test classpath, prod by default |
| PORT | HTTP port, default 8080 |
| JANA_DB_ADMIN_PASSWORD | Local bootstrap only |
| JANA_DB_USER, JANA_DB_PASSWORD | Runtime login municipal_app and required secret |
| JANA_MIGRATION_USER, JANA_MIGRATION_PASSWORD | Separate municipal_migration login and required secret |
| JANA_PG_HOST, JANA_DATABASE, JANA_PG_PORT | Required production host and database, port 5432. Dev 127.0.0.1, janaseva, 15432 |
| JANA_REDIS_HOST, JANA_REDIS_PORT, JANA_REDIS_PASSWORD | Production host required, default port 6379, password required in all deployments. Dev loopback |
| JANA_ORIGINS | Comma-separated exact HTTPS origins. Empty for same-origin proxy |

## Future cloud deployment

Build from backend/ on Render. Set prod explicitly and supply managed secrets, verified TLS with PostgreSQL root CA in the client trust location and a trusted TLS Redis endpoint. Provision a non-superuser schema owner for Flyway and a separate runtime account with CONNECT and USAGE only until explicit object grants exist. Do not run local init scripts against managed services. Restrict infrastructure and environment overrides to operators. Terminate HTTPS at a trusted edge and preserve the browser origin through the Netlify proxy. Recheck forwarded headers, cookie security, CSRF and timeouts before enabling login. Rehearse quotas, backups, cold starts, memory and load separately. No SLA or free OTP/inference assumption.

Future settings only, currently unused: JWT_ISSUER, JWT_AUDIENCE, JWT_KEY_REFERENCE, MACHINE_ISSUER, MACHINE_AUDIENCE, FASTAPI_URL, OTP_PROVIDER_REFERENCE, PRIVATE_STORAGE_BUCKET. Use separate managed signing keys and provider credentials. See guru.md for worker-only HF secret names. No signing keys or developer accounts generated.

## Local production rehearsal

After building `docker build -t jana-step1:local backend`, run `python infra/production-smoke.py` from the project root on Windows with Git OpenSSL, JDK keytool and Docker. It creates disposable TLS services on an internal network. Keep .local private. Override production endpoints using JANA_* settings. The guard enforces the shipped verified JDBC template, rejects a separate migration URL and rejects Redis URL overrides. Future MACHINE_SCOPES must be audience-specific and restricted to the grants in guru.md.

For the proposed 72-hour demo, check Render PostgreSQL TLS, Upstash TLS and connection quotas, Netlify proxy origin handling, and separate FastAPI hosting. Exercise 10–50 concurrent users before committing to capacity. Confirm OTP charges and free-tier limits independently. No cloud setup is required locally.
