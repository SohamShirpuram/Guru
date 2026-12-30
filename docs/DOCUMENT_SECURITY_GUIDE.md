# Document Security Guide

## 1. Storage & Validation ([DocumentService.java](file:///C:/Projects/GURU/backend/src/main/java/com/janaseva/document/DocumentService.java))
- **Storage:** Private Supabase Storage bucket `GURU` (`SUPABASE_URL`, `SUPABASE_SECRET_KEY`).
- **Limits & Validation:** `5 MB` max size, path-traversal filename rejection (`..`, `/`, `\`), executable (`MZ`) rejection, strict PDF/PNG/JPEG magic-byte signature validation, randomized storage keys, and SHA-256 digest persistence.
- **Quarantine Enforcement:** `download()` explicitly blocks any document whose `upload_status` is not `UPLOADED` or `CLEAN` (`403 DOCUMENT_QUARANTINED`).

## 2. Malware Scanning ([ClamAvClient.java](file:///C:/Projects/GURU/backend/src/main/java/com/janaseva/document/ClamAvClient.java))
- Implements ClamAV `zINSTREAM` protocol (`CLAMAV_ENABLED=false` by default for 512 MiB Render Free compatibility).
- Verified via `ClamAvClientTest` using harmless EICAR test signature (`INFECTED`) and benign PDF (`CLEAN`), plus fail-closed `UNAVAILABLE` when disabled or unreachable.
- **Production Limitation:** Until an external ClamAV/malware scanner endpoint is connected, `DocumentService` fails closed (`503 SCANNER_UNAVAILABLE`) in `prod` if `ScanStatus.UNAVAILABLE` is passed.
