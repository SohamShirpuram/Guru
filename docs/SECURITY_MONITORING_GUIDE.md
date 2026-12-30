# Security Monitoring Guide

## 1. Detection & Tamper-Evident Audit Chain (`V17` & `SecurityMonitorService`)
- `foundation.security_detections` captures `id`, `event_type`, `severity` (`INFO`, `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`), `actor_id`, `source_key`, `detail` (capped at 256 chars), `correlation_id` (from SLF4J MDC), and `occurred_at`.
- `foundation.audit_chain` links every detection sequentially using `HmacSHA256(prev_hmac | event_ref | epoch_millis)` keyed by `JANA_AUDIT_HMAC_SECRET`.
- `SecurityMonitorService.verifyChainIntegrity()` recomputes the full chain and returns `false` on any modification, deletion, or reordering.

## 2. Limitations
Application-level HMAC chaining provides tamper detection against runtime SQL modification (`municipal_app` lacks `UPDATE`/`DELETE` grants on `V17` tables), but does not replace external WORM log shipping if a database superuser is compromised.

## 3. Health & Actuator Exposure
- Only `/actuator/health` is exposed (`management.endpoints.web.exposure.include: health`, `show-details: never`, `show-components: never`).
