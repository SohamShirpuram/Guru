# Integration Issues & External Dependencies

1. **Frontend Hosting Domain (Netlify):** Live Netlify URL is not yet assigned; `JANA_ORIGINS`, `APP_FRONTEND_URL`, and cross-origin cookie behavior (`SameSite=None` vs shared custom domain) remain pending.
2. **GURU V3 AI Model:** Hosted separately and not yet available (`GURU_AI_ENABLED=false`). Manual complaint submission and rule-based severity/routing remain fully operational.
3. **Google OAuth & Gmail API:** `AUTH_GOOGLE_ENABLED=false` in [render.yaml](file:///C:/Projects/GURU/render.yaml) until the live Render callback URL (`<APP_BACKEND_URL>/api/v1/auth/oauth/google/callback`) is registered in Google Cloud Console.
4. **Cloudflare Turnstile:** `TURNSTILE_ENABLED=false` until Cloudflare Turnstile widget keys are provisioned.
5. **Inline Malware Scanning:** Omitted from 512 MiB Render Free container (`EXC-001` in [SECURITY_EXCEPTION_REGISTER.md](file:///C:/Projects/GURU/docs/SECURITY_EXCEPTION_REGISTER.md)).
