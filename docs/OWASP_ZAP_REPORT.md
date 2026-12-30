# OWASP ZAP API Security Report

## 1. Status
- **Execution:** `BLOCKED / INCOMPLETE` locally — pulling `ghcr.io/zaproxy/zaproxy:stable` (~1.5 GB) stalled for >16 minutes on the local network (`docker images ghcr.io/zaproxy/zaproxy` empty), so `zap-baseline.py` did not complete.
- **Compensating Verified API Security Evidence:**
  - `DefenceInDepthSecurityIT` (`5/5` passing): verified `Content-Security-Policy`, `Referrer-Policy`, `Permissions-Policy`, `400` on malformed JSON (no `trace`), `415` on `text/plain`, safe `4xx` on SQLi/XSS payloads, `401` on `/api/v1/grievances`, `OutboundUrlValidator` SSRF blocking, `DistributedRateLimiter` `429`/`503`, `TurnstileService` replay/dummy rejection, and `SecurityMonitorService` HMAC chain integrity.
  - `AuthorizationIT` (`13/13`), `SessionIT` (`12/12`), `FullAuthAndBusinessSecurityIT` (`2/2`).
