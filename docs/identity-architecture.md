# Identity storage and security boundaries

Step 2 adds persistence only to the foundation schema. No login, registration, invitations over a network, authorization decision or token issuer is available. The HTTP policy is unchanged. The [specification](GURU-V3-STEP2-FULL.md) governs this work.

## Relationship diagram

Each child row has one required parent per solid double-bar end, or zero or one for nullable references. A parent can have zero to many children except the optional one-to-one credential and profiles. The last two edges represent generated profile checks. Additional composite FKs constrain combinations of these same edges.

```mermaid
erDiagram
    users ||--o| user_credentials : user_id
    users ||--o{ user_contacts : user_id
    users ||--o{ external_identities : user_id
    users ||--o| citizen_profiles : user_id
    users ||--o| admin_profiles : user_id
    users ||--o| officer_profiles : user_id
    municipalities ||--o{ departments : municipality_id
    departments ||--o{ sub_departments : department_id
    municipalities ||--o{ wards : municipality_id
    officer_profiles ||--o{ officer_assignments : officer_id
    municipalities ||--o{ officer_assignments : municipality_id
    departments ||--o{ officer_assignments : department_id
    sub_departments o|--o{ officer_assignments : section_id
    wards o|--o{ officer_assignments : ward_id
    roles ||--o{ role_permissions : role_id
    permissions ||--o{ role_permissions : permission_id
    users ||--o{ user_role_assignments : user_id
    roles ||--o{ user_role_assignments : role_id
    municipalities o|--o{ user_role_assignments : municipality_id
    officer_profiles o|--o{ user_role_assignments : officer_id
    officer_assignments o|--o{ user_role_assignments : assignment_id
    users ||--o{ account_invitations : user_id
    users ||--o{ account_invitations : invited_by
    users ||--o{ account_status_history : user_id
    users o|--o{ account_status_history : actor_id
    service_accounts ||--o{ service_permissions : service_id
    admin_profiles o|--o{ user_role_assignments : admin_owner
    citizen_profiles o|--o{ user_role_assignments : citizen_owner
```

## Human identity and contact claims

A UUID represents one human across profiles. Public codes are independent keys. Login methods can coexist. No user credential row means passwordless. Multiple device sessions are a later concern. No national ID fields. Unknown contacts cannot be used to merge people.

Identifiers.email strips surrounding whitespace, keeps the trimmed display form and lowercases the full address using Locale.ROOT. This intentionally treats local parts as case-insensitive for this product. Restricted ASCII dot atoms, DNS labels, 64-character local and 254-character overall limits apply. Preserve dots and plus tags. No provider aliases, quoted mailboxes or internationalized addresses. Identifiers.mobile accepts explicit international numbers or Indian ten-digit mobiles starting 6–9. Remove single spaces or hyphens between digits, canonicalize Indian national input to +91 and store only canonical mobile digits with leading plus. E.164 shape checks are not ownership or carrier validation. No SMS, OTP or WhatsApp integration.

A pending contact expires in 15 minutes through IdentityWriter. The SQL maximum is 24 hours. Competing pending claims are permitted. Only a verified row owns the normalized key. NULL verified_at means unverified. The transition requires a live claim and clears expires_at. Never change a verified value or owner in place. Future verification must check evidence and expiry in one transaction, abort on uniqueness conflict, rate-limit and purge expired claims, and require renewed proof before reassignment. Future provider linking must validate issuer against a configured provider, signature, audience, nonce, expiry and exact subject, require authenticated account control and explicit linking, and never trust matching email alone. Issuer plus subject is unique across provider aliases. HTTPS issuer is mandatory for current external bindings. No provider token is stored.

## Hierarchy and role reference

Municipality → department → section. A municipality also owns wards. Multiple scoped bindings may exist per officer. Null ward covers the whole assigned unit. Section requires the same department, ward the same municipality. Department-level scope excludes a section. Replace grants and assignments together in a transaction on transfer. Composite keys protect against cross-owner or cross-unit grants. Grants.inSection requires the human, municipality, section and optional ward and only returns matching section bindings. It does not grant access or infer inherited authority.

| Role | Required scope | Profile |
|---|---|---|
| CITIZEN | SELF | Citizen |
| OFFICER | SECTION | Officer with matching assignment |
| SECTION_HEAD | SECTION | Officer with matching assignment |
| DEPARTMENT_HEAD | DEPARTMENT | Officer with matching assignment |
| MUNICIPAL_ADMIN | MUNICIPAL | Administrator |
| SECURITY_ADMIN | MUNICIPAL | Administrator |
| SUPER_ADMIN | GLOBAL | Administrator |

The vocabulary identity:read_self and identity:read_scope reserves self and jurisdictional reads. There are zero seeded grants, including for SUPER_ADMIN. COLLECTOR, AI_OPERATOR and AI_REVIEWER await explicit approval and a later migration. GUEST is a future separate temporary principal for eligible minor grievances only. GURU_SERVICE is a service principal, never a human role.

Pipeline A requires login for major grievances, explicit citizen confirmation, jurisdiction, assignment and sensitive-case review. Pipeline B requires authenticated citizens, private document ownership, separately authorized human approval or rejection and audit of sensitive reads. Future policy must check live account state, permissions, assurance, ownership, assignment, sensitivity and pipeline on each operation. No domain records or blanket admin overrides.

## Lifecycle and machine identities

AccountState maps all six states in the table reference. Pending creation is transactional with contact and initial event. Future transitions must validate authorized actor, expected old state, reason and admissible next state, append history and revoke sessions atomically. System events can omit an actor. Optimistic versions protect against stale merges. History is append-only. No automated transitions, deletion workflow or reset. Credential hashes require Argon2id PHC form. Enforce audited hash parameters, salts and password policy in a later credential writer. Increment credential_version for revocation on reset. Digests require 64 lowercase hex characters. Future writers must generate high-entropy tokens and digest them securely before persistence. Syntax does not prove entropy. Invitation consumption is irreversible and must occur before expiry. Future consumers must verify digest and intended recipient atomically.

Distinct service UUIDs with unique codes have INACTIVE, ACTIVE, SUSPENDED and terminal REVOKED states. An enabled credential requires a digest. Changing a digest advances credential_version. No default service, secret, role inheritance or grants. GURU_API scopes are allowlisted in service_permissions. JANA_CALLBACK accepts only ai:result:return. Future deployments should use separate clients, audit actor and rotation events with UUID, time and version, check audience, active state, scope, proof, replay and revocation at runtime. No AI approval authority. No human credentials or DB/cache access for FastAPI. [Private HF governance](guru.md) governs independent credentials, export and promotion. No automatic export, provider access, AI dependencies or data imports.

## Migration and operations

V1 remains unchanged. V2 creates tables, immutable binding triggers and explicit grants. V3 seeds inert reference definitions. V4 restricts non-owner creation and status history, revokes direct status updates and adds a unique initial event. Apply all versions in order before admitting traffic. Provision municipal_app without owner, superuser or BYPASSRLS privileges before migrations, grant CONNECT and USAGE as in infra/init.sh. Use a separate schema owner. If the role is absent the conditional grants are skipped. Custom role names need reviewed equivalent grants before use. Never run the backend as owner. SELECT on identity data remains trusted backend access. Application-level authorization is still required. Use protected backups and roll forward only. Shared development data was not migrated during verification.

## Table reference

All 20 tables below share immutable UUID keys, creation and update instants and an optimistic version. Non-null fields are explicit. No cascading deletes. Every primary and unique constraint creates a unique index. FK references use foundation through the migration search path. Additional indexes follow. Exact trigger and privilege definitions are in [V2](../backend/src/main/resources/db/migration/V2__identity.sql) and [V4](../backend/src/main/resources/db/migration/V4__pending_only.sql).

[Complete column and index reference](identity-tables.md)
