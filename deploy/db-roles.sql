-- DP1: the two database roles from docs/deployment.md section 1c.
--   al_owner  runs Flyway (SPRING_FLYWAY_USER/PASSWORD) and owns the tables
--   al_app    what the application connects as (POSTGRES_USER): NOSUPERUSER NOBYPASSRLS, only
--             SELECT/INSERT/UPDATE/DELETE on tables and USAGE/SELECT on sequences, so row-level
--             security (V23) applies to it. RlsStartupCheck refuses to start in prod otherwise.
--
-- Run as the database's admin user (the staging container's superuser, or the RDS master user),
-- passing the passwords as psql variables so they never sit in a file or in shell history:
--
--   psql "host=... dbname=apartmentledger user=<admin> sslmode=require" \
--        -v owner_password="$AL_OWNER_PASSWORD" -v app_password="$AL_APP_PASSWORD" \
--        -v ON_ERROR_STOP=1 -f deploy/db-roles.sql
--
-- Safe to run again: it creates what is missing and re-applies the grants. Run it once before the
-- first deploy, and once more after Flyway's first run (for the grants on existing tables).

\set ON_ERROR_STOP on

-- Roles (created only if missing; the password is set either way). ALTER only sets the password:
-- on RDS the master user may not touch the SUPERUSER or BYPASSRLS attributes, and CREATE already
-- leaves both off.
SELECT format('CREATE ROLE al_owner LOGIN PASSWORD %L NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE', :'owner_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'al_owner') \gexec
SELECT format('ALTER ROLE al_owner LOGIN PASSWORD %L', :'owner_password') \gexec

SELECT format('CREATE ROLE al_app LOGIN PASSWORD %L NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE', :'app_password')
WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'al_app') \gexec
SELECT format('ALTER ROLE al_app LOGIN PASSWORD %L', :'app_password') \gexec

-- On RDS the master user is not a superuser: it must be a member of al_owner to grant on its
-- behalf below. Harmless on a real superuser.
GRANT al_owner TO CURRENT_USER;

-- The owner creates and alters the schema (PostgreSQL 15+ no longer lets everyone create in public).
GRANT CONNECT, TEMPORARY ON DATABASE apartmentledger TO al_owner;
GRANT USAGE, CREATE ON SCHEMA public TO al_owner;

-- The application: connect and use the schema, nothing more.
GRANT CONNECT ON DATABASE apartmentledger TO al_app;
GRANT USAGE ON SCHEMA public TO al_app;
REVOKE CREATE ON SCHEMA public FROM al_app;

-- Tables and sequences Flyway creates later (as al_owner).
ALTER DEFAULT PRIVILEGES FOR ROLE al_owner IN SCHEMA public
  GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO al_app;
ALTER DEFAULT PRIVILEGES FOR ROLE al_owner IN SCHEMA public
  GRANT USAGE, SELECT ON SEQUENCES TO al_app;

-- Tables and sequences that already exist (a database migrated before these roles existed).
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO al_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO al_app;

-- Check: neither role may bypass row-level security.
SELECT rolname, rolsuper, rolbypassrls FROM pg_roles WHERE rolname IN ('al_owner', 'al_app') ORDER BY rolname;
