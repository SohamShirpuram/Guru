# Backup and Recovery Guide

See also [BACKUP_AND_RECOVERY_GUIDE.md](file:///C:/Projects/GURU/docs/BACKUP_AND_RECOVERY_GUIDE.md).

## 1. Encrypted Local Export (`infra/backup-export.ps1`)
- Executes `pg_dump -U municipal_migration -Fc janaseva` against the PostgreSQL container.
- Encrypts the custom-format dump using Windows `CurrentUser` DPAPI (`ProtectedData`) to `%LOCALAPPDATA%\JanaSeva\backups\janaseva-<timestamp>.dump.dpapi` and deletes the unencrypted `.dump` file.

## 2. Render Free PostgreSQL Limitations & Recovery
- Render Free PostgreSQL does not provide long-term automated point-in-time recovery.
- Export a backup before any schema migration or live demo, and store it outside Git-tracked paths.
