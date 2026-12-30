# Cloud Security Setup (Cloudflare, Render, Upstash, Supabase)

## 1. Cloudflare Edge & Turnstile
1. Proxy DNS (`A`/`CNAME`) through Cloudflare with **Full (strict)** SSL/TLS.
2. Enable Cloudflare Turnstile in the Cloudflare dashboard and set:
   - `TURNSTILE_ENABLED=true`
   - `TURNSTILE_SECRET_KEY=<widget-secret>`
   - `jana.turnstile.expected-hostname=<your-frontend-domain>`
3. **Render Free Origin Residual Risk:** Render Free web services do not support private VPC/IP-allowlist ingress restrictions; direct `.onrender.com` origin requests can bypass Cloudflare WAF. Backend rate limiting (`DistributedRateLimiter`), `TurnstileService`, and authentication remain enforced independently in Spring Boot.

## 2. Render PostgreSQL Least-Privilege Provisioning
Render provisions the primary database user (`municipal_migration`). Before first production traffic, connect as `municipal_migration` and create/grant `municipal_app` with non-DDL privileges and `SELECT, INSERT` on `foundation.security_detections` and `foundation.audit_chain`, then set `JANA_DB_PASSWORD` in Render's secret environment variables.

## 3. Upstash Redis
- Host: `skilled-turtle-265354.upstash.io`, Port: `6379`, Username: `default`, TLS enabled (`SPRING_DATA_REDIS_SSL_ENABLED=true`).
- Supply `SPRING_DATA_REDIS_PASSWORD` as a Render secret (`sync: false`).
