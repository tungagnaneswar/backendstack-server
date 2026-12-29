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

## Authentication schema and rollout

[Migration 014](migrations/014_auth_integrity.sql) follows 013. The matching file under `src/main/resources/db/migrations/` is the same script. Apply one copy using the schema owner. Application role permissions stay unchanged.

| Table | Ownership and lifecycle |
| --- | --- |
| `users` | UUID primary key. Unique index on `lower(email)` matches login lookup. Verification status and timestamp must agree. |
| `email_verification_tokens` | One unused verification digest per user, bound to the original address. Resending replaces the pending link. |
| `password_reset_tokens` | One unused reset digest per user. A successful reset updates the password and access version and clears sessions. |
| `user_tokens` | Multiple sessions per user. A user and expiry index supports session cleanup. |
| `user_onboarding` | A separate optional row per user. First-time learners finish onboarding after signing in. |

Both email token tables require a 64-character lowercase hexadecimal digest, expiry after creation, and usage within the token lifetime. Existing rows are validated during migration. No accounts are merged and no links are discarded.

1. Check the following counts on a staging copy. Rehearse the migration there. Plan a low-traffic window because validation and index creation take locks.
2. Deploy the client first. It reads both existing query links and new fragment links.
3. After migration 013, run `psql -X -v ON_ERROR_STOP=1 -f db/migrations/014_auth_integrity.sql` against the intended database as schema owner. On failure the transaction rolls back. Resolve conflicts before retrying.
4. Deploy the server with a configured mail provider. Check delivery of both link types in a test mailbox. Email link rewriting must preserve URL fragments.

```sql
SELECT count(*) AS conflicting_email_groups FROM (
  SELECT lower(email) FROM public.users GROUP BY lower(email) HAVING count(*) > 1
) AS conflicts;
SELECT count(*) AS inconsistent_verifications FROM public.users
WHERE email_verified <> (email_verified_at IS NOT NULL);
SELECT count(*) AS verification_conflicts FROM (
  SELECT user_id FROM public.email_verification_tokens WHERE used_at IS NULL
  GROUP BY user_id HAVING count(*) > 1
) AS conflicts;
SELECT count(*) AS reset_conflicts FROM (
  SELECT user_id FROM public.password_reset_tokens WHERE used_at IS NULL
  GROUP BY user_id HAVING count(*) > 1
) AS conflicts;
```

Registration and verification digest creation commit together on the authentication data source. The bounded in-memory mail queue runs after commit. Restarts can drop pending messages. Monitor mail delivery errors and use resend for recovery.

Rate limits are per server process and reset on restart. Each 15-minute window allows 60 login requests per IP and 15 per email, and 15 registrations per IP and four per email. Coordinate limits across replicas at the gateway for multi-instance deployments. Enable proxy forwarding only behind a trusted ingress that overwrites the forwarded client address.
