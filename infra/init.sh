#!/bin/sh
set -eu
psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" <<'SQL'
\getenv runtime DB_PASSWORD
\getenv migration MIGRATION_PASSWORD
CREATE ROLE municipal_app LOGIN PASSWORD :'runtime';
CREATE ROLE municipal_migration LOGIN PASSWORD :'migration';
REVOKE ALL ON DATABASE janaseva FROM PUBLIC;
GRANT CONNECT ON DATABASE janaseva TO municipal_app, municipal_migration;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
CREATE EXTENSION IF NOT EXISTS pg_trgm WITH SCHEMA public;
CREATE EXTENSION IF NOT EXISTS vector WITH SCHEMA public;
CREATE SCHEMA foundation AUTHORIZATION municipal_migration;
GRANT USAGE ON SCHEMA foundation TO municipal_app;
SQL
