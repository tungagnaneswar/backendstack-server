# BackendStack database design

The Java Backend Community uses one PostgreSQL database. [The Prisma schema](../schema.prisma) defines 41 models after the [Java curriculum migration](../curriculum/README.md). Eight come from the original Prisma schema, two match tables managed by the existing support script, and 31 cover the other application data. The public catalogs now come from PostgreSQL through [Express routes](../../src/modules/catalog/catalog.routes.cjs) and [queries](../../src/modules/catalog/catalog.cjs). The client reads those routes at request time. The original TypeScript data serves the one-time importer and regression tests only. No MongoDB service is needed.

## Getting started

The importer and offline checks look for the sibling folder `backendstack-client`. Set `CLIENT_PROJECT_DIR` to the absolute client folder when the repositories are checked out separately.

- Start Express in `backendstack-server` with `npm run dev`. Keep all PostgreSQL settings on the server.
- Start Next.js in `backendstack-client` with `npm run dev`. Set `API_URL` to the server-reachable Express origin when needed. The server components otherwise use `NEXT_PUBLIC_API_URL` or `http://localhost:5000/api`. Both an origin and a URL ending in `/api` are supported.
- Public read routes under `/api/catalog` include `courses`, `courses/:course/:lesson`, `tracks`, `practice`, `practice/:track/:id`, `articles`, `articles/:slug`, `jobs`, `resources`, `voice-questions` and `interview-questions`. Prices come from the existing `/api/payments/plans` endpoint. Missing details return HTTP 404. Query errors return HTTP 503. Pages do not switch to bundled fixtures.
- The public practice detail API intentionally includes the published teaching solution, examples and browser test cases. Never place confidential grading tests there.
- Signed-in progress, personal drafts, solved problems, job saves, resource pins, account preferences and completed practice reports use PostgreSQL. Guests keep their local work. The editor and practice runner still execute in the browser.

## Account and reporting routes

Requests under `/api/learning` use the existing access token plus an `X-Account-Id` header. The verified token identifies the user. The header detects stale browser tabs after an account switch. Responses are private and uncached. Public support forms, including lesson correction feedback, accept anonymous writes.

| Method and relative path | Behavior |
| --- | --- |
| GET `/` | Load completion dates, awarded XP, badge codes, job IDs, pinned IDs, solved IDs, join date and theme. Streaks use consecutive local calendar days. |
| PUT `/lessons` | Complete a published lesson by course and lesson slug. Retrying cannot award XP twice. |
| PUT `/lists/{jobs,pins,solved}/:id` | Set the requested membership explicitly with a boolean `saved`. |
| GET or PUT `/drafts/:id` | Use version zero to create and the returned version to edit. A conflict returns HTTP 409. Preserve unsaved text and reload before reconciling. |
| POST `/attempts/:id` | Record browser-reported outcomes and case statuses against an immutable revision. Passing submissions update the personal checklist atomically. No source code or console output is stored in this report. |
| POST `/import` | Profile → Achievements imports guest completions, solves, jobs and pins on request. Only published IDs are accepted. Guest drafts can be copied separately in an empty account editor. The local copy stays intact. |
| PUT `/theme`, PUT `/password` | Update the profile theme or verify the current password, replace its hash and invalidate refresh tokens. Existing short-lived access tokens expire normally. |
| POST or GET `/interviews` | Explicitly save the current prompt and transcript or retrieve the ten latest saved answers for this account. No audio or simulated score is stored. |
| GET `/quizzes` | Read published quiz titles, question counts and submitted attempt counts. |
| GET or POST `/quizzes/:id` | Read published prompts and options, or submit an ordered array of zero-based choices. The database grades each attempt and returns explanations after submission. |
| POST `/lessons/visit` | Record a signed-in visit once per account, lesson and UTC day. |
| GET `/admin/learning` and `/admin/lessons` | The analytics permission grants access to aggregate activity over 28 UTC days. |
| POST `/contact` | Validate and store a contact message. No external email is sent. |
| GET `/admin/{users,content,analytics,contact}` | Admin or superadmin only. Read the latest 100 users, publication totals, aggregate activity or latest 50 contact messages. |

Run [the integration tests](check-learning.cjs) through `node prisma/design/verify.cjs`. The test server binds to a loopback port and uses isolated test accounts and an in-memory database. No application credentials are required.

## Which module owns each record?

| Module | Tables | How to use them |
| --- | --- | --- |
| Registration, login, profile and preferences | `users`, `user_tokens`, `user_profile` | Keep one account per email and at most one profile per user. Store password and refresh token hashes. Revoke token rows on logout. Keep preferences and notification switches in profile JSON. |
| Courses and reading | `courses`, `course_catalog`, `lessons`, `lesson_sections` | Attach a unique public slug to an existing course UUID. Resolve `/courses/{course}/{lesson}` within that course. Order lessons and anchored sections by position. |
| Dashboard and completed lessons | `lesson_completions`, `badges`, `user_badges` | Record a lesson once per learner. Sum the XP awarded at completion. `/my-articles` currently lists completed lessons. Keep those separate from editorial articles. |
| Practice library | `practice_tracks`, `practice_problems`, `problem_versions`, `practice_cases` | Keep stable problem IDs across revisions. Store track, company attribution, topic filters and a resource link on the problem. Version the prompt, two examples, constraints, two hints, starter, solution and cases. |
| Practice workspace | `practice_drafts`, `practice_solves`, `practice_attempts`, `practice_case_results` | Save one editable draft and one optional personal checkmark per user and problem. Store each run or submission separately with its exact revision and case outcomes. |
| Interview prep and mock interviews | `interview_questions`, `interview_sessions`, `interview_turns` | Publish Q&A by category. If the learner opts into history, save the actual prompts, replies, feedback and optional 1–10 scores. Identify fallback responses. Exclude audio. |
| Quizzes | `quizzes`, `quiz_questions`, `quiz_attempts`, `quiz_answers` | The quiz list reads published records. Quizzes can belong to courses. Store ordered questions, options and one answer per question per attempt. |
| Articles and blog | `articles` | Address by slug. Keep a byline snapshot, ordered blocks, cover, tags and optional comparison data. Show only articles with a publication time at or before now. |
| Jobs | `jobs`, `saved_jobs` | Preserve curated job IDs, organization, posting details, requirements, verification and source links. Save once per user. |
| Resources | `resources`, `pinned_resources` | Preserve resource IDs, category, tags, price label and external URL. Pins belong to a learner. |
| Pricing, payments and subscriptions | `subscription_plans`, `payments`, `user_subscriptions`, `payment_events` | Keep INR decimals, provider identifiers, entitlement periods and unique webhook event IDs. A plan can change price without rewriting the amount paid. |
| Contact, feedback and support | `contact_messages`, `support_feedback`, `support_gift_cards` | Accept public forms without an account. Separate general messages, categorized feedback and the restricted redemption queue. |
| Uploads | `uploaded_files` | One metadata row per bucket and object key. Associate a user or course where appropriate. File bytes stay in object storage. |
| Admin, users, content and analytics | `admin_audit_log` and the owning tables above | Authorize using the account role. Record actor, action, target type, target ID and time. Count events or aggregate source rows for reports. |
| Schema tracking | `_migrations` | Existing filename ledger mapped to Prisma `migrations`. The SQL below is outside the legacy runner. |

Careers uses the jobs catalog. Product, solution, about and legal pages contain site copy. Resume suggestions can remain stateless. Avoid persisting uploaded resumes or model prompts by default. File uploads and admin edit history remain separate from these read-only reports.

## Relationships

Read each line from left to right. `||` means one, `o|` means optional, and `o{` means zero or more. The diagrams show the main joins. The Prisma schema lists every column, index and deletion rule.

### Accounts and learning

```mermaid
erDiagram
    users ||--o| user_profile : configures
    users ||--o{ user_tokens : authenticates
    courses ||--o| course_catalog : publishes
    courses ||--o{ lessons : contains
    lessons ||--o{ lesson_sections : orders
    lessons ||--o{ lesson_completions : earns
    users ||--o{ lesson_completions : completes
    users ||--o{ user_badges : receives
    badges ||--o{ user_badges : defines
    users ||--o{ saved_jobs : saves
    jobs ||--o{ saved_jobs : identifies
    users ||--o{ pinned_resources : pins
    resources ||--o{ pinned_resources : identifies
```

[Course progress query](course-progress.sql) returns totals, XP, percentage and the next lesson for each published course. When a learner finishes the course, the first lesson becomes the review link. To prevent two tabs awarding XP twice, insert the completion with `ON CONFLICT (user_id, lesson_id) DO NOTHING`. Only award badges on a new row. Compute streaks from distinct completion dates in the learner's time zone, ending today or yesterday. Aggregate completions before joining many-to-many tables so each award is counted once.

### Practice

```mermaid
erDiagram
    practice_tracks ||--o{ practice_problems : groups
    practice_problems ||--o{ problem_versions : revises
    problem_versions ||--o{ practice_cases : defines
    users ||--o{ practice_drafts : edits
    practice_problems ||--o{ practice_drafts : starts
    users ||--o{ practice_solves : marks
    practice_problems ||--o{ practice_solves : tracks
    users ||--o{ practice_attempts : runs
    problem_versions ||--o{ practice_attempts : evaluates
    practice_attempts ||--o{ practice_case_results : reports
    practice_cases ||--o{ practice_case_results : identifies
```

1. **Author.** Create a draft revision with a null `published_at`. Use one-based positions. Validate example input, output and explanation strings in the API. For Java and DSA store a Java expression and expected expression. For SQL store fixture SQL and expected rows. Hibernate and Spring Boot use review criteria.
2. **Publish.** Lock the revision in a transaction. Confirm runnable exercises have consecutive cases starting at 1 and at least two examples. Confirm reviews have no executable cases. Set `published_at` last and mark the problem published. Database triggers freeze that revision and its cases. Publish corrections as a higher revision. Hide the parent problem to withdraw it.
3. **Read.** [Practice list query](practice-list.sql) selects one published revision per problem, with an optional track filter. Only return learner-facing fields. The Solution tab and public browser exercises use reference answers. Keep future private tests out of the public API.
4. **Edit.** Match both the authenticated user and `lock_version` when saving. Increment the version on success. A zero-row update indicates a stale draft. Ask the learner to reconcile changes.
5. **Run and submit.** Run uses cases 1 and 2. Submit uses all cases. Store a finished attempt and its results in one transaction. Retry with the same request UUID. Validate the expected case set before accepting a passing report. The two foreign keys on each result prevent mixing revisions.
6. **Track progress.** A manual mark or passing browser submission can update the checklist. Client-generated results are self-reported. Keep verified grading separate if a server-side evaluator is introduced. Never execute learner SQL or Java against this application database.

### Assessment and billing

```mermaid
erDiagram
    users ||--o{ interview_sessions : starts
    interview_sessions ||--o{ interview_turns : records
    courses o|--o{ quizzes : includes
    quizzes ||--o{ quiz_questions : contains
    users ||--o{ quiz_attempts : takes
    quizzes ||--o{ quiz_attempts : receives
    quiz_attempts ||--o{ quiz_answers : includes
    quiz_questions ||--o{ quiz_answers : identifies
    users ||--o{ payments : makes
    subscription_plans ||--o{ payments : prices
    payments o|--o{ payment_events : identifies
    users ||--o{ user_subscriptions : holds
    subscription_plans ||--o{ user_subscriptions : defines
    payments o|--o{ user_subscriptions : funds
```

Quiz options use zero-based indexes. Validate the learner's index against the question's option count, check attempt ownership and reject changes after submission in the service. Grade on the server and omit the answer key until submission. Create a new quiz for changes after attempts exist.

The diagram reflects the current billing cardinality. For the optional stricter model, one payment can fund at most one subscription. The payment callback and webhook must share a transaction routine. Verify provider data, compare the amount, currency and order, lock the user and payment in a consistent order, return the existing grant for a retry, then expire the old grant and create the new one. Reserve a verified webhook's event ID in the same transaction. Check both status and expiration when granting access.

## Verification and rollout

Run these commands in `backendstack-server` with both projects' dependencies installed.

```powershell
.\node_modules\.bin\prisma.cmd validate
node prisma/design/verify.cjs
npm.cmd test
```

[The verification script](verify.cjs) uses the sibling client's existing `tsx` and PGlite packages. It constructs PostgreSQL databases in memory and never connects to the configured server. It checks table names against Prisma, loads the current TypeScript catalogs as fixtures, exercises both queries and tests constraint failures. A second database checks that records survive installation over the support script's original tables. This is a compatibility test. It does not import content into an application database.

### Installing the initial catalog on a new database

The configured database already has the migration marker `backendstack-01-modules-and-catalog` in `_migrations`. Do not rerun the baseline. Subsequent content changes belong in PostgreSQL.

1. On a completely empty development database only, run [00-empty-only.sql](00-empty-only.sql) to reconstruct the eight original Prisma models. This does not create plans, environment-specific grants or provider configuration.
2. On an existing installation, back up the database, run [preflight.sql](preflight.sql) and compare the baseline and support definitions. The oldest standalone SQL uses UUID user IDs. The application expects integer IDs. Reconcile any mismatch first.
3. With dependencies installed in both sibling projects, run `node prisma/design/install.cjs` from the server for a dry run. It rolls back the DDL and data. Run `node prisma/design/install.cjs --apply` to commit. The script runs [01-modules.sql](01-modules.sql), inserts [catalog fixtures](catalog-seed.cjs), freezes published exercise revisions, verifies counts and records the marker in one transaction. It exits unchanged if already installed, and refuses to seed over preexisting courses without a mapping.
4. Apply [04-voice-prompts.sql](04-voice-prompts.sql) for the voice key points column and three prompts before starting the catalog API. Apply [03-blog-drafts.sql](03-blog-drafts.sql) once for the seven original blog summaries. They lack article bodies and stay unpublished until the content and full article metadata have been completed. Run `node prisma/design/verify.cjs` for isolated round-trip and constraint tests. Compare published routes and rendered pages in staging. The installer is for initial setup only. Record subsequent schema changes in separate migrations.
5. After access roles and grants are installed, follow the [Java curriculum guide](../curriculum/README.md) for the catalog, quizzes, protected lesson visits and reports.
6. [02-billing-guards.sql](02-billing-guards.sql) is optional and excluded from installation. First make both payment handlers safe to retry, check preflight counts, reconcile any anomalies and schedule a reviewed migration.

The module SQL contains PostgreSQL checks and triggers outside Prisma's schema language. Preserve these when generating future migrations. Never run the old migration set over this baseline. Importing browser progress records newly completed lessons at import time. The original browser progress lacks individual completion timestamps.

### Data handling

- Use server-side publication filters and a least-privilege application role. Limit admin audit writes to inserts. Store action identifiers without raw request bodies. Review retention before enabling account deletion because the existing schema cascades user deletion into payment rows.
- The existing gift card controller stores and returns plaintext claim codes. The support mapping preserves compatibility. Restrict access, redact codes from responses and logs, and migrate to protected storage with controlled redemption before production use.
- Keep interview history optional. Define deletion and retention rules for drafts, interview text, contact details, support IP addresses and expired tokens. Clear unowned files through a reviewed object-storage cleanup process.
- Use ordered relational rows for data that needs per-item progress or foreign keys. Use arrays for simple tags and JSON for typed article blocks, example objects and expected SQL rows. Validate those payloads in the API. Set `updated_at` explicitly on raw SQL updates to match Prisma-managed writes.
