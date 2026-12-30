# Incident Response Plan

## 1. Severity Classification
- **SEV-1 (Critical):** Suspected secret leak (`JANA_PROD_KEYS`, `SUPABASE_SECRET_KEY`, DB credentials), `SecurityMonitorService.verifyChainIntegrity()` returning `false`, or unauthorized privileged access.
- **SEV-2 (High):** Sustained brute-force / OTP abuse (`OTP_ABUSE`), IDOR attempt (`IDOR_ATTEMPT`), or Redis rate-limiter outage.
- **SEV-3 (Medium/Low):** Isolated malformed-input spikes or single-account lockouts.

## 2. Containment & Eradication
1. **Compromised JWT/Session Keys:** Rotate `JANA_PROD_KEYS`, restart Render service (all existing JWTs invalidated), and revoke active refresh sessions in PostgreSQL.
2. **Compromised Secret (HMAC / Supabase / Gmail / Google):** Rotate secret in provider dashboard and Render environment variables immediately.
3. **Abuse Spike:** Enable/tighten Cloudflare WAF rules and verify `TURNSTILE_ENABLED=true`.
4. **Audit Verification:** Run `verifyChainIntegrity()` and export `foundation.security_detections` and `foundation.audit_chain` before remediation.
