# Pipeline B — Municipal Application Workflow (`Modules 13–15`)

1. **Service Master (`ApplicationService`):** Configurable per municipality (`application_service_types`) with required document types and target department.
2. **Application Intake:** **Authenticated `CITIZEN` only** (`GUEST` rejected with `403 FORBIDDEN`). Draft -> Confirm & Idempotent Submit (`JS-APP-YYYY-XXXXXXXX`).
3. **Document Upload (`DocumentService`):** Validates file size (`<= 5 MB`), rejects path traversal & executables (`MZ`), validates magic bytes (`%PDF`, PNG, JPEG), computes SHA-256, stores under safe UUID key, audits every upload/download.
4. **Verification (`DocumentVerificationService`):** Detects missing required documents; records AI OCR recommendations (`RECOMMEND_APPROVE`/`REVIEW`/`REJECT`); enforces **human-only** final approval/rejection with mandatory reason (`AI` blocked with `403 FORBIDDEN`).
