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

## Adaptive voice interviews

Run [015](migrations/015_adaptive_voice.sql) once as the owner after 04 voice prompts, 05 access, 010 sessions, 011 onboarding and UUID conversion. Use PostgreSQL 15 or newer. The resource copy is identical. Test against a staging copy first. The migration publishes three additional practice questions, links the original three by opening text, adds reference and evaluation storage and widens the original turn score check to 0–100. It preserves historical scores. Check the meaning of any legacy 1–10 grades before comparing them. A customized catalog needs a question_rubrics row for each extra prompt.

```sh
psql -X -v ON_ERROR_STOP=1 -f db/migrations/015_adaptive_voice.sql
```

Deploy the Java server and client together. The application only uses runtime grants. With no migration it continues to offer the existing catalog and limited fallback grading. A running round uses an in-memory snapshot for up to two hours, subject to eviction at 1,000 sessions. Use sticky routing with multiple servers. Restarting a process ends active rounds.

### Content and personalization

* Each published question owns its voice_points and reference answer. Match its scenario, two probes, hint, acceptable alternatives and misconception to the same assessment. Recheck linked material when editing the catalog. Before a pilot, have a subject expert review the starter notes, acceptable alternatives and grading criteria.
* Retrieval selects up to three reviewed chunks by topic, publication and PostgreSQL text rank at session start. The same sources guide follow-ups and evaluation. References are returned for review. No candidate transcript is embedded. To enable optional cosine ranking run [voice-vectors.sql](design/voice-vectors.sql) with pgvector available and populate both embedding columns offline with the same 1536-dimensional model, using question text and chunk body respectively. Refresh both when content or model changes. Without vectors the default retrieval remains available.
* The scenario option uses a curated incident for Core and Stretch. Foundation starts with the catalog question. Guided mode asks up to two follow-ups, then invites grading. Live mode uses conversational instructions for this limit. Voice delivery depends on the selected provider and device. Keep OPENAI_API_KEY on the server for live audio. GEMINI_API_KEY is optional for structured text. No keys are required for typed practice with estimates.
* The most recent five model evaluations per topic drive difficulty. Below 55 starts Foundation, at least 80 starts Stretch. One missed point from the latest model grade can guide the next probe. Recommendations deprioritize topics seen in the past 15 minutes, then prioritize scores below 65 and the chosen track. Keyword estimates affect recency only. Human ratings flag problems for review and never change a grade automatically.
* Grading stores conversation exchanges, feedback and a report for authenticated rounds. Apply a retention policy before opening to users. Deleting a session cascades to its evaluation and rating. Avoid personal or employer data in answers. The browser supplies the transcript, which is suitable for practice only.

### Validation

Run `psql -X -v ON_ERROR_STOP=1 -f db/tests/voice.sql` only in an empty disposable PostgreSQL cluster. It creates a mock role, ownership function and tables. Run Maven tests and client tests separately.

For pilot sessions, use a consenting participant and compare candidate quotes, missed points and scores with two independent technical reviews. Include interrupted answers, corrections, requests to pause, background noise, weak connections and valid alternative approaches. Track time from end of speech to first audio, premature interruptions, transcription errors, grading disagreements and user ratings by topic. Calibrate difficulty and scoring thresholds from those observations before claiming accuracy.

## Monthly and yearly catalog

Run [016](migrations/016_yearly_plans.sql) once on the intended database as the catalog owner after seeding the original plans. The app role stays read-only. The file runs as plain SQL in the hosted SQL editor or via psql.

```sh
psql -X -v ON_ERROR_STOP=1 -f db/migrations/016_yearly_plans.sql
```

| Tier | 30 days (INR) | 365 days (INR) |
| --- | ---: | ---: |
| Basic | 249.50 | 2495 |
| Pro | 499.50 | 4995 |
| Elite | 999.50 | 9995 |

The monthly plans retain their IDs. The migration halves the original monthly prices once and charges ten times the reduced monthly rate for annual access. It copies features to new annual IDs without changing existing payments or expiry dates. An unexpected price, missing monthly tier or inactive matching plan aborts the transaction.

Check the six rows in the public plans endpoint and the period selector on /pricing. This does not enable automatic renewal. Run `psql -X -f db/tests/pricing.sql` only in a disposable empty database.
