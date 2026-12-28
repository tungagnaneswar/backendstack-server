# BackendStack PostgreSQL Schema, RLS & Migrations

All SQL setup, least-privilege Row-Level Security (RLS) policies, and schema migrations live in this directory so the Java Spring Boot backend manages the database schema cleanly without requiring Node.js/Prisma.

## Contents

- [`migrations/`](migrations/): Initial sequential table definitions (`001`–`004`).
- [`design/`](design/): Module tables, billing webhook guards, voice interview prompts, least-privilege PostgreSQL RLS policies (`05-access.sql`), support/jobs cleanup (`09-remove-support-and-jobs.sql`), learning reports (`learning.sql`), and [`SECURITY.md`](design/SECURITY.md).
- [`../src/main/resources/db/migrations/010_add_interviewer_personality_to_sessions.sql`](../src/main/resources/db/migrations/010_add_interviewer_personality_to_sessions.sql): Adds `personality_id`, `personality_name`, `voice_id`, `question_id`, and `personality_snapshot` (`jsonb`) to `public.interview_sessions`, plus column-level `GRANT UPDATE (ended_at)` to `backendstack_app`.

## Running Migrations Safely

Because the Spring Boot runtime role (`backendstack_app`) intentionally operates under strict least privilege without table ownership or DDL permissions (enforced on startup by `DatabasePrivilegeVerifier`), run schema/migration SQL files as the PostgreSQL schema owner:

```bash
psql -h "$DB_HOST" -p "$DB_PORT" -U "<postgres_owner_user>" -d "$DB_NAME" -f src/main/resources/db/migrations/010_add_interviewer_personality_to_sessions.sql
```
