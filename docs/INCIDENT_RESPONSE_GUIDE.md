# Incident Response Guide

See [INCIDENT_RESPONSE_PLAN.md](file:///C:/Projects/GURU/docs/INCIDENT_RESPONSE_PLAN.md) for severity tiers and containment playbooks.

## Quick Verification & Forensics Commands
1. **Verify Audit Chain Integrity:** Invoke `SecurityMonitorService.verifyChainIntegrity()` against `foundation.audit_chain` (`V17`).
2. **Encrypted Backup Export:** Run `powershell -File infra/backup-export.ps1` to create a DPAPI-encrypted `pg_dump -Fc` outside Git-tracked directories.
3. **Full Security Verification:** Run `powershell -NoProfile -ExecutionPolicy Bypass -File infra/security-verify.ps1`.
