# BackendStack access controls

## Who can do what

| Application role | Access |
| --- | --- |
| user | Published learning content and the learner's own profile, practice history, interviews, progress and billing |
| admin | Learner access plus the capabilities assigned by a superadmin |
| superadmin | All capabilities plus account access management and the audit log |

The Users screen lets a superadmin promote or demote accounts, suspend and restore sign-in, and select admin permissions individually. New promotions start with no permissions selected. Grant all content collections or select courses, lessons, problems, articles, resources, jobs, interviews and quizzes individually. Users, analytics, support and billing remain separate. Ordinary accounts cannot receive administrative permissions. This interface cannot create or edit other superadmins.

Each access edit uses an optimistic version check and invalidates the account's sessions in the same transaction. The next protected request checks the actual database session and permissions. Password changes revoke all sessions as well. Only the opaque session ID and account ID are used from an access token. A signed refresh token is single-use.

## Installation for an existing database

Use the server project root. Confirm the provider, project, database name, backup and deployment environment first. Set DB_HOST, DB_PORT and DB_NAME in .env. Copy .env.migration.example to .env.migration.local and set MIGRATION_DB_USER and MIGRATION_DB_PASSWORD for the schema owner. It must be able to create roles. Role names are cluster-wide. Use separate clusters or adapt the names for additional environments. The installer deliberately stops on conflicting role names.

1. Download the trusted project CA from the database provider. For Aiven, use the PostgreSQL service Overview page. Set DATABASE_CA_FILE to the PEM path or supply DATABASE_CA_PEM through the secret manager. The API verifies the hostname as well as the certificate chain.
2. Confirm that the intended first superadmin already owns the account. Registration alone does not verify email ownership. Set BOOTSTRAP_EMAIL only in the installer process. The installer requires exactly one matching account.
3. Run `npm run security:install` for a transaction that rolls back. Review the outcome. A failure before commit leaves existing roles and data intact. Do not run the SQL file directly.
4. During cutover, stop old instances with owner credentials. Run `npm run security:install -- --apply` once. It generates the runtime and authentication logins and new JWT signing secrets, leaves .env.migration.local untouched, and replaces local .env after verifying both logins. Existing sessions must sign in again. Remove BOOTSTRAP_EMAIL from the shell.
5. For deployment configure DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASSWORD, AUTH_DB_USER, AUTH_DB_PASSWORD, JWT_SECRET, JWT_REFRESH_SECRET and the trusted CA through the deployment secret manager. Each JWT key must be independent and contain at least 32 random bytes. Keep migration credentials outside the running API. Configure the exact frontend origin in CLIENT_URL, use the same-origin API proxy and set RAZORPAY_WEBHOOK_SECRET before enabling billing.
6. Run `npm run build`, start the API, then check sign-in, access to another learner's data being denied, the Users page and payment reports with a test account. Verify the old owner connection is no longer used by any deployment.

The migration writes .env.runtime.local before commit to allow recovery if a managed service blocks a new login. If a failure occurs after staging, check the migration marker backendstack-05-access in public._migrations before retrying. If committed, keep the staged credentials and resolve the connection or file error. Never print secret files or put them in Git. Do not switch the API back to an owner login.

## Content Library
After installing access controls run `npm run library:install` to dry-run the database changes, then `npm run library:install -- --apply`. Existing content grants include all eight collections. Superadmins manage grants in Users & permissions. Use the collection tabs at /content to create and edit drafts, publish, move to Trash or restore as draft. Trashed rows retain their IDs and reserved slugs and positions. Restore does not republish. Published lessons and course quizzes also require a published parent course to appear to learners. The app cannot permanently delete content, including when the acting account is a superadmin.

## Enforcement and tests

The regular runtime inherits backendstack_app. The credential login inherits backendstack_auth and may execute only the credential functions in the bs schema. The migration owner retains schema ownership. The API checks the effective privileges of both runtime logins at startup. Use the normal session helpers for private queries so a pooled connection cannot carry an identity outside its transaction. The verified webhook context is a trusted backend boundary and must only be entered after raw-body signature verification.

Run `npm test` for isolated authorization, role grants, session rotation, TLS configuration, installation rollback and webhook checks. Run `node prisma/design/verify.cjs` with the sibling client dependencies installed for the full catalog and learning checks. Both use disposable in-memory PostgreSQL databases.
