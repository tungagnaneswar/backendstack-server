# BackendStack Server

Express and PostgreSQL REST API for **BackendStack**, a Java backend engineering learning platform.

## Purpose

`backendstack-server` provides the authenticated backend, curriculum store, learning telemetry, billing integration, and database security boundary for [`backendstack-client`](https://github.com/tungagnaneswar/backendstack-client). It manages:

- **Authentication & Session Security**: Cookie-based JWT access tokens with single-use refresh token rotation, password-change/access-edit session revocation, and `bs.*` security-definer functions executed under a separate least-privilege PostgreSQL auth login.
- **Database-Enforced RBAC**: Separation between `backendstack_app` (runtime), `backendstack_auth` (credentials), and migration ownership, with startup checks (`verifyRuntime`, `verifyAuth`) that refuse owner credentials or incomplete security migrations.
- **Curriculum, Learning Progress & Assessments**: Published catalog queries, learner progress/drafts/attempts, daily deduplicated lesson visits, server-graded quizzes, admin analytics reports, and the `reservation-lab` Spring Boot 3.5 + PostgreSQL 17 curriculum module.
- **Billing & Support**: Razorpay order creation, raw-body webhook signature verification, contact messages, feedback, and gift card support workflows.

## Tech Stack

- **Runtime & Framework**: Node.js (CommonJS `.cjs`), Express 4
- **Database & ORM**: PostgreSQL (`pg`) + Prisma (`@prisma/client`, `@prisma/adapter-pg`)
- **Security**: `jsonwebtoken`, `bcrypt` / `bcryptjs`, `cookie-parser`, `cors`, TLS CA verification (`DATABASE_CA_FILE` / `DATABASE_CA_PEM`)
- **Integrations**: Razorpay (`razorpay`), `log4js`
- **Testing & Verification**: `node --test` backed by disposable in-memory PostgreSQL (`@electric-sql/pglite`)

## Project Structure

```text
src/
├── server.cjs               # Express app, origin/CORS/CSRF checks, JSON & webhook rawBody parsing, startup DB checks
├── config/                  # Runtime & auth DB pools, TLS CA enforcement, session query scoping, NGINX proxy setup
├── database/                # Database migrations and seeders
├── middlewares/             # Auth, permission/superadmin, and error middlewares
├── modules/
│   ├── auth/                # /api/auth (login, register, refresh, me, logout) & account access helpers
│   ├── catalog/             # /api/catalog (published courses, tracks, practice, articles, jobs, resources, questions)
│   ├── course/              # /api/courses
│   ├── learning/            # /api/learning (progress, drafts, attempts, quizzes, lesson visits, interviews, admin reports)
│   ├── payment/             # /api/payments (Razorpay orders, verification, raw-body webhook)
│   ├── profile/             # /api/profile
│   ├── interview/           # /api/interview
│   ├── resume/              # /api/resume
│   ├── support/             # /api/support
│   ├── user/                # /api/users
│   └── upload/              # Upload helpers
└── utils/                   # Logger and response helpers
prisma/
├── schema.prisma            # Prisma schema
├── design/                  # Schema SQL migrations, SECURITY.md, access-install.cjs, verify.cjs
└── curriculum/              # Release 06 Java backend curriculum, SQL installers, and reservation-lab Spring Boot project
deploy/
└── nginx/                   # Same-host NGINX reverse proxy config and proxy tests
tests/                       # Isolated authorization, session, installation, and webhook test suites
```

## Setup & Configuration

1. **Install dependencies** (`postinstall` runs `prisma generate`):

   ```bash
   npm install
   ```

2. **Configure environment variables**

   Copy `.env.example` to `.env` (never commit `.env`, `.env.*.local`, or `*.pem` files):

   | Variable | Purpose | Required |
   | --- | --- | --- |
   | `PORT` | HTTP listen port (`5000` default) | No |
   | `NODE_ENV` | `development` or `production` | Yes |
   | `BEHIND_NGINX` | Set `true` only behind the same-host proxy in `deploy/nginx/` (binds to loopback and trusts 1 hop) | Production proxy |
   | `CLIENT_URL` | Comma-separated allowed browser origins (default `http://localhost:3000`) | Yes |
   | `DB_HOST`, `DB_PORT`, `DB_NAME` | PostgreSQL hostname, port and database shared by all three roles | Yes |
   | `DB_USER`, `DB_PASSWORD` | Application login with membership in `backendstack_app` | Yes |
   | `AUTH_DB_USER`, `AUTH_DB_PASSWORD` | Separate authentication login with membership in `backendstack_auth` | Yes |
   | `DATABASE_CA_FILE` / `DATABASE_CA_PEM` | Trusted PostgreSQL CA certificate path or PEM content | Managed TLS DBs |
   | `JWT_SECRET` | Random signing secret, >= 32 bytes | Yes |
   | `JWT_REFRESH_SECRET` | Independent random refresh secret, >= 32 bytes, distinct from `JWT_SECRET` | Yes |
   | `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` | Razorpay credentials and raw-body webhook secret | For billing |
   | `GEMINI_API_KEY` | Gemini API key | Optional AI routes |
   | `AWS_REGION`, `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `S3_BUCKET_NAME` | AWS S3 media configuration | Optional uploads |

   Enter each password as its literal value. Quote it in dotenv files if it contains spaces or a `#`. The API, Prisma and migration scripts pass separate fields to the PostgreSQL driver. The empty URL field in the Prisma 6 schema is required by its parser.

   For migration jobs, copy `.env.migration.example` to `.env.migration.local` and fill in `MIGRATION_DB_USER` and `MIGRATION_DB_PASSWORD`, or supply them in an isolated migration environment. Keep those credentials out of the running API. `src/server.cjs` refuses to start with owner DB roles or missing `05-access` security setup.

3. **Install database security controls & curriculum**

   Review [prisma/design/SECURITY.md](prisma/design/SECURITY.md) and [prisma/curriculum/README.md](prisma/curriculum/README.md) first:

   ```bash
   # Dry-run access control migration (rolls back automatically)
   npm run security:install
   # Apply during cutover
   npm run security:install -- --apply

   # Dry-run / apply the Java curriculum and PostgreSQL and MongoDB courses
   npm run content:install
   npm run content:install -- --apply

   # Enable collection permissions, recoverable Trash and audit logging after security:install
   npm run library:install
   npm run library:install -- --apply
   ```

4. **Start the API server**

   ```bash
   npm run dev
   ```

## Real Usage Walkthrough

### 1. Health Check & Public Catalog (`curl`)

```bash
# Verify API startup
curl -sS http://127.0.0.1:5000/

# Read published courses and practice problems
curl -sS http://127.0.0.1:5000/api/catalog/courses
curl -sS http://127.0.0.1:5000/api/catalog/practice
```

### 2. Cookie Auth, Lesson Visit Tracking & Server-Graded Quizzes (`curl`)

Protected `/api/learning/*` routes authenticate via `HttpOnly` cookies (`accessToken` / `refreshToken`) and require the `X-Account-Id` header matching the active user ID:

```bash
# Sign in and store session cookies
curl -fsS -c cookies.txt -H "Content-Type: application/json" \
  -d '{"email":"learner@example.com","password":"your-password"}' \
  http://127.0.0.1:5000/api/auth/login

# Fetch current account (note user.id for X-Account-Id)
curl -fsS -b cookies.txt http://127.0.0.1:5000/api/auth/me

# Load learner state, quizzes, and record a lesson visit
curl -fsS -b cookies.txt -H "X-Account-Id: 1" http://127.0.0.1:5000/api/learning
curl -fsS -b cookies.txt -H "X-Account-Id: 1" http://127.0.0.1:5000/api/learning/quizzes
curl -fsS -b cookies.txt -H "X-Account-Id: 1" -H "Content-Type: application/json" \
  -d '{"course":"java","lesson":"first-java-program"}' \
  http://127.0.0.1:5000/api/learning/lessons/visit

# Log out and revoke refresh token
curl -fsS -b cookies.txt -c cookies.txt -X POST http://127.0.0.1:5000/api/auth/logout
```

### 3. Verify the Full Platform Offline & Run the Reservation Lab

Run the isolated verification suites against disposable PGlite (no external PostgreSQL required):

```bash
npm test
npm run content:verify
```

To try the companion Spring Boot 3.5 + PostgreSQL 17 idempotency & concurrency project directly, see [prisma/curriculum/reservation-lab/README.md](prisma/curriculum/reservation-lab/README.md):

```bash
cd prisma/curriculum/reservation-lab
# Set temporary LAB_DB_PASSWORD and LAB_READER_PASSWORD first
docker compose up -d --wait db
mvn test
```

## Scripts

| Command | Description |
| --- | --- |
| `npm run build` | Generate Prisma client (`prisma generate`) |
| `npm run dev` | Start API with `nodemon src/server.cjs` |
| `npm run dev:server` | Start API with `node src/server.cjs` |
| `npm test` | Run authorization, session, TLS/installation, and webhook tests (`node --test tests/*.test.cjs`) |
| `npm run security:install` | Dry-run (or `-- --apply`) database role & access-control installer |
| `npm run content:install` | Dry-run (or `-- --apply`) curriculum installer |
| `npm run library:install` | Dry-run the Content Library migration or commit with `-- --apply` |
| `npm run content:verify` | Run full catalog, curriculum, auth, quiz, and report verification against PGlite |
| `npm run content:examples` | Verify Java curriculum snippets and practice references (requires JDK 21) |

## Additional Documentation

- [Database Access Controls & Security Guide](prisma/design/SECURITY.md)
- [Base Schema & Design Scripts](prisma/design/README.md)
- [Java Curriculum & Verification Guide](prisma/curriculum/README.md)
- [Reservation Lab Workbook & Setup](prisma/curriculum/reservation-lab/README.md)
- [Same-Host NGINX Reverse Proxy Setup](deploy/nginx/README.md)
