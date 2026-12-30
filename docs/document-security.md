# Document Security Architecture (`Modules 14–15`)

- **Path Traversal & Filename Isolation:** Rejects `..`, `/`, `\` in original filenames; stores files under generated `<pipeline>-<uuid>.bin` keys in `jana.storage.local-dir`.
- **Content Validation:** Rejects empty/oversized (`> 5 MB`) files, executables (`MZ`), and mismatched magic-byte signatures (`application/pdf`, `image/png`, `image/jpeg`).
- **Malware Scanning:** `ScanStatus.INFECTED` rejected; `ScanStatus.UNAVAILABLE` fails closed (`503 SERVICE_UNAVAILABLE`) in `prod` profile and marks `QUARANTINED` in dev/test.
- **Access Control & Auditing:** Only document owner or authorized officer may download; every `UPLOAD`, `DOWNLOAD`, `VERIFY`, and `REJECT` is recorded in `foundation.document_access_audit`.
