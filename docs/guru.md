# GURU V3 trust boundaries

Design only. No inference, callback, service token, model download, dataset export or login is implemented. No AI credentials enter Spring startup. Loss of AI, artifact storage or Hugging Face must leave citizen and officer authentication operational.

Spring verifies the human session, permission, jurisdiction, assignment, ownership, sensitivity and pipeline before each request and again before accepting a result. Never send passwords, OTPs, refresh/access tokens, MFA secrets or database credentials. FastAPI receives no PostgreSQL or Redis route, account or secret. Enforce that with private networking, egress restrictions and separate secret stores when deploying. Raw models receive minimised inputs only.

Use TLS and a short-lived client-credentials token from a machine issuer for audience guru-api. Issue only grievance.recommend for A or application.extract for B. Never accept human tokens there. Pass a correlation UUID, pseudonymous subject, approved purpose and minimum case scope. Use single-use short-lived private retrieval references limited to one authorised document. Validate size, MIME, schema, pipeline and case before sending. Validate response schema, approved model and adapter digest, evidence references against the authorised case, confidence range and human review flag. Reject unknown versions and unsolicited fields. Never execute model instructions. A requires citizen confirmation before registration, officer-controlled resolution and no automatic closure. B requires officer approval or rejection. Neither pipeline can confer permissions.

Bound timeouts, retries only on idempotent operations, isolate outages with a circuit breaker and route failures to pending review. Optional callbacks require a distinct client, audience jana-callback, result.submit scope, signature, expiring timestamp, stored single-use nonce and correlation match. Revoke the client, invalidate outstanding grants and block callbacks immediately on compromise.

## Hugging Face governance

Private by default. No public forks or automatic sync. All human roles below require explicit appointment and scoped server-side permission. Proposed AI roles grant nothing by default.

| Repository | Human authority | Machine token (future secret name) |
| --- | --- | --- |
| Private dataset per pipeline | Designated data steward authorises export after privacy review | HF_EXPORT_WRITE only on approved destination, HF_TRAIN_READ only on approved source |
| Separate private evaluation dataset | Evaluation custodian approves version | HF_EVAL_READ restricted to evaluator |
| Private model and LoRA staging | Training operator may submit candidates | HF_TRAIN_WRITE limited to staging |
| Private release models and adapters | Independent release manager approves promotion after evaluation | HF_PROMOTE_WRITE restricted to publisher, HF_INFERENCE_READ read-only for approved releases |

No service can approve its own work. Use separate fine-grained credentials per workload, environment and repository. Inject only into the responsible worker from a secret manager or secure environment. Never pass to frontend, Git, images, prompts, logs or raw models. No HF token in the backend. Inference gets no dataset access. Restrict egress and validate exact immutable revision and checksum against a signed allowlist before loading. Refuse latest, unknown datasets, adapters, evaluations or model combinations. Production uses a verified local release or fails closed on AI operations only.

Permit only approved synthetic or redacted material with lawful provenance. Exclude authentication stores, passwords, OTPs, JWTs, refresh tokens, MFA secrets, identity documents and live complaints. No automatic export. Require field allowlists, redaction review and secret/PII scan. Record source, purpose, licence, pipeline, transformation, reviewer, approval time, immutable commit, version and SHA-256 of every file in an access-controlled manifest. Link model, adapter, evaluation, training data and rollback versions. Audit access without sensitive payloads. Rotate by issuing narrower replacement, verifying and revoking old credentials. On suspected exposure revoke immediately, halt jobs, quarantine affected releases, audit downloads and reapprove before resuming.

## Future pipeline inputs and review

A accepts multilingual text, voice and photos. Category, location, severity and routing remain suggestions until the citizen reviews and confirms the draft. Route sensitive cases to authorised human review. B uses private uploads, OCR, quality, extraction, completeness, consistency and policy checks for officer review. Qwen3-4B with LoRA, ASR, RAG, vector retrieval, rules, SLA monitoring and versioned feedback remain independent future components. Only reviewed learning records may enter an approved export. No live processing is connected here.
