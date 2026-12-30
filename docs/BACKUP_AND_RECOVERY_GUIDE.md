# Backup and Recovery Guide

## 1. Local Encrypted Backups (`infra/backup-export.ps1`)
- Runs `pg_dump -U municipal_migration -Fc janaseva` against the PostgreSQL container.
- Encrypts the custom-format dump at rest using Windows `CurrentUser` DPAPI (`System.Security.Cryptography.ProtectedData`) and deletes the raw `.dump` file immediately.
- Default output directory: `%LOCALAPPDATA%\JanaSeva\backups\` (outside the Git repository).

## 2. Render PostgreSQL Backups
- Render Free PostgreSQL does not provide automated long-term point-in-time recovery. Schedule periodic `pg_dump` exports prior to major schema migrations or demos.
- Never commit `.dump`, `.bak`, or `.dpapi` files to the repository (enforced by `.gitignore`).
