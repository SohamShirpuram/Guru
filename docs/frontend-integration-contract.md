# Frontend Integration Contract (React / Vite -> Spring Boot)

- **Gating Status:** `jana.features.business-api-enabled=false` in production until Auth Steps 6–10 are complete.
- **Response Envelope:** `ApiResponse<T>` (`{success, data, error: {code, message}, correlationId, timestamp}`).
- **Headers:**
  - `X-Correlation-ID`: Optional UUID echoed in responses & logs.
  - `Idempotency-Key`: Required on complaint/application submission retries; scoped to `(actor_id, operation, key)`.
  - `Accept-Language`: `en`, `mr`, or `hi` for localized labels and GURU fallback messages.
- **Offline Draft Guidance:** Frontend should persist unsent drafts locally in `IndexedDB`/`localStorage` and retry submission with the same `Idempotency-Key` on network recovery.
- **Guest Tracking:** Requires both `publicRef` (`JS-YYYY-XXXXXXXX`) and the unguessable `guestToken` issued at submission.
