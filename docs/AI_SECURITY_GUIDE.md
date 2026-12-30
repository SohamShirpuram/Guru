# GURU V3 AI Security Guide

## 1. Trust Boundary
GURU V3 is an external FastAPI inference service treated as an **untrusted client/advisor**. It has **zero** direct access to PostgreSQL, Redis, Supabase Storage, JWT signing keys, or user credentials.

## 2. Current State
- `GURU_AI_ENABLED=false` and `jana.features.ai-mode=DISABLED` by default.
- The backend starts and serves all manual and rule-based grievance workflows without requiring AI credentials or a live model.

## 3. Enforcement Rules
- **Machine Identity:** Dedicated `GURU_SERVICE` role with short-lived scoped tokens.
- **No Autonomous Actions:** GURU cannot submit complaints without explicit citizen confirmation, cannot resolve complaints, cannot modify user roles, and cannot reorder queues.
- **Backend Policy Validation:** AI-recommended categories, departments, and severities are validated against authoritative PostgreSQL configuration and deterministic safety rules.
- **SSRF & Timeout:** Outbound AI calls must pass `OutboundUrlValidator.validateHttpsPublic` and enforce bounded timeouts.
