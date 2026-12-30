# Frontend Security Requirements (Netlify + React/Vite)

## 1. Output Encoding & XSS Prevention
- Treat all citizen-submitted fields (complaint descriptions, names, addresses), document metadata, and GURU AI summaries as **untrusted text**.
- Never use `dangerouslySetInnerHTML` or unescaped HTML injection.

## 2. Content Security Policy (CSP) & Headers
Configure Netlify `_headers` with:
- Strict `Content-Security-Policy` restricting `script-src 'self' https://challenges.cloudflare.com`, `frame-ancestors 'none'`, and `connect-src` limited to the Render backend API URL.
- `Referrer-Policy: strict-origin-when-cross-origin`
- `X-Content-Type-Options: nosniff`

## 3. Cross-Origin Auth & Cookies
- `HttpOnly`, `Secure` refresh cookies require `SameSite=None` when Netlify (`*.netlify.app`) and Render (`*.onrender.com`) are on different eTLD+1 domains.
- Modern browsers with third-party cookie blocking may block cross-site refresh cookies; for production, host frontend and backend under a shared custom domain (e.g., `app.example.gov` and `api.example.gov`) so `SameSite=Lax` works reliably.
- Never embed `SUPABASE_SECRET_KEY`, `TURNSTILE_SECRET_KEY`, or OAuth client secrets in Vite `VITE_*` variables.
