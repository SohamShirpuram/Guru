# OWASP ZAP API Security Report

## 1. Status
- **Execution:** `BLOCKED` locally (`EXC-005`) — `223 GB` disk free; both `ghcr.io/zaproxy/zaproxy:stable` and `zaproxy/zap-stable` stalled mid-layer-pull on the local network.
- **Recovery Command (once network/registry allows):**
  `docker run --rm --network host -v "${PWD}:/zap/wrk:rw" zaproxy/zap-stable zap-baseline.py -t http://127.0.0.1:8080 -J zap-report.json -r zap-report.html`
- **Compensating Verified API Security Evidence:**
  - `DefenceInDepthSecurityIT` (`5/5` passing): verified `Content-Security-Policy`, `Referrer-Policy`, `Permissions-Policy`, `400` on malformed JSON (no `trace`), `415` on `text/plain`, safe `4xx` on SQLi/XSS payloads, `401` on `/api/v1/grievances`, `OutboundUrlValidator` SSRF blocking, `DistributedRateLimiter` `429`/`503`, `TurnstileService` replay/dummy rejection, and `SecurityMonitorService` HMAC chain integrity.
  - `AuthorizationIT` (`13/13`), `SessionIT` (`12/12`), `FullAuthAndBusinessSecurityIT` (`2/2`), `ConventionalSearchAndGatewayIT` (`2/2`).
