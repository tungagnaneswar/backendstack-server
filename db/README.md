# BackendStack PostgreSQL Schema, RLS & Migrations

All SQL setup, least-privilege Row-Level Security (RLS) policies, and schema migrations live in this directory so the Java Spring Boot backend manages the database schema cleanly without requiring Node.js/Prisma.

## Contents

- [`migrations/`](migrations/): Initial sequential table definitions (`001`–`004`).
- [`design/`](design/): Module tables, billing webhook guards, voice interview prompts, least-privilege PostgreSQL RLS policies (`05-access.sql`), support/jobs cleanup (`09-remove-support-and-jobs.sql`), learning reports (`learning.sql`), and [`SECURITY.md`](design/SECURITY.md).
- [`../src/main/resources/db/migrations/010_add_interviewer_personality_to_sessions.sql`](../src/main/resources/db/migrations/010_add_interviewer_personality_to_sessions.sql): Adds `personality_id`, `personality_name`, `voice_id`, `question_id`, and `personality_snapshot` (`jsonb`) to `public.interview_sessions`, plus column-level `GRANT UPDATE (ended_at)` to `backendstack_app`.
- [`migrations/011_create_user_onboarding_table.sql`](migrations/011_create_user_onboarding_table.sql): Creates `public.user_onboarding` (`id` UUID PK, `user_id` UUID UNIQUE) with `own_onboarding` RLS policy (`user_id = (SELECT bs.actor())`) and least-privilege grants for `backendstack_app`.
- [`migrations/012_convert_user_ids_to_uuid.sql`](migrations/012_convert_user_ids_to_uuid.sql): Converts `public.users(id)`, all referencing `user_id` / `actor_id` / `owner_id` foreign keys, `user_onboarding(id)`, and `bs.*` security functions/policies to `uuid`.
- [`migrations/013_create_email_verification_and_reset_tables.sql`](migrations/013_create_email_verification_and_reset_tables.sql): Adds `email_verified` / `email_verified_at` to `public.users`, creates `email_verification_tokens` and `password_reset_tokens` tables with hashed single-use tokens, and exposes strict `SECURITY DEFINER` `bs.*` functions only to `backendstack_auth`.

## Running Migrations Safely

Because the Spring Boot runtime role (`backendstack_app`) intentionally operates under strict least privilege without table ownership or DDL permissions (enforced on startup by `DatabasePrivilegeVerifier`), run schema/migration SQL files as the PostgreSQL schema owner:

```bash
psql -h "$DB_HOST" -p "$DB_PORT" -U "<postgres_owner_user>" -d "$DB_NAME" -f src/main/resources/db/migrations/010_add_interviewer_personality_to_sessions.sql
```
