# Jana Seva 3.0 — Business Backend Architecture

```mermaid
flowchart LR
  FE["React / Vite Frontend (Netlify)"] -->|"HTTPS + RS256 JWT + Cookies"| GW["Spring Security Gateway"]
  GW -->|"Auth & RBAC"| AUTH["Auth / Identity / Session / OTP (V1-V7)"]
  GW -->|"Pipeline A"| GRV["Grievance, Draft, Conversation, Severity, Routing, Queue, SLA"]
  GW -->|"Pipeline B"| APP["Municipal Applications, Document Storage & Verification"]
  GW -->|"Analytics & Tracking"| OPS["Tracking, Notifications, Scoped Analytics"]
  GRV --> PG[("PostgreSQL 17 (V1-V14)")]
  APP --> PG
  OPS --> PG
  GRV -->|"Non-authoritative context/pos"| RD[("Redis 7")]
  GRV -->|"MOCK / LIVE / DISABLED"| AI["GuruGatewayService"]
  APP -->|"MOCK / LIVE / DISABLED"| AI
  AI -->|"HTTPS + Machine Token"| FAST["GURU V3 FastAPI (Separate Service)"]
```

- **Modular Monolith:** `com.janaseva.{common,audit,monitoring,category,grievance,conversation,draft,severity,routing,queue,workflow,application,document,verification,ai,notification,tracking,analytics}` built on top of `com.janaseva.auth.{identity,rbac,otp,security}`.
- **Authoritative Data:** PostgreSQL 17 (`foundation` schema, Flyway `V1`–`V14`).
- **Ephemeral/Cache:** Redis 7 for rate limits, OTP digests, temporary conversation context, and non-authoritative queue position cache.
