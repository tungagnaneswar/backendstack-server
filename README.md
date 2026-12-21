# BackendStack Server

Express and PostgreSQL API for the **BackendStack** Java backend learning platform. Provides cookie-based JWT authentication with single-use refresh token rotation, database-enforced RBAC and session isolation, course/learning progress APIs, Razorpay billing and raw-body webhook verification, user profiles, interview/resume routes, and support endpoints.

## Tech Stack

- **Runtime & Framework**: Node.js (CommonJS `.cjs`), Express 4
- **Database & ORM**: PostgreSQL via `pg` and Prisma (`@prisma/client`, `@prisma/adapter-pg`)
- **Security & Auth**: `jsonwebtoken`, `bcrypt` / `bcryptjs`, `cookie-parser`, `cors`, least-privilege PostgreSQL roles (`backendstack_app` & `backendstack_auth`) with `bs` credential functions and session-scoped queries
- **Integrations**: Razorpay (`razorpay`), `log4js`
- **Testing**: Node built-in test runner (`node --test`) backed by `@electric-sql/pglite`

## Project Structure

```text
src/
├── server.cjs               # Express setup, CORS/CSRF origin guards, webhook rawBody capture, startup DB privilege checks
├── config/                  # Runtime & auth DB pools, TLS CA enforcement, session query scoping, NGINX proxy setup
├── database/                # Migrations and seed scripts
├── middlewares/             # Auth, permission/admin, and error handling middlewares
├── modules/
│   ├── auth/                # Authentication, sessions, refresh rotation, and account access management (/api/auth)
│   ├── learning/            # Learner progress, attempts, and activity (/api/learning)
│   ├── catalog/             # Published catalog endpoints (/api/catalog)
│   ├── course/              # Course read/write endpoints (/api/courses)
│   ├── payment/             # Razorpay checkout & raw-body webhook verification (/api/payments)
│   ├── user/                # User directory & administration (/api/users)
│   ├── profile/             # Learner profile management (/api/profile)
│   ├── resume/              # Resume suggestions (/api/resume)
│   ├── interview/           # Interview prep endpoints (/api/interview)
│   ├── support/             # Support, gift cards, feedback, and contact messages (/api/support)
│   └── upload/              # Upload helpers
└── utils/                   # Logging and shared utilities
prisma/
├── schema.prisma            # Prisma PostgreSQL schema
├── curriculum/              # Curriculum content and SQL/catalog installers
└── design/                  # Schema migrations, SECURITY.md, access control installer, and verification scripts
deploy/
└── nginx/                   # Same-host NGINX reverse proxy config and tests
tests/                       # Isolated authorization, session, installation, and webhook test suites
```

## Getting Started

1. **Install dependencies**

   ```bash
   npm install
   ```

   (`postinstall` runs `prisma generate`.)

2. **Configure environment variables**

   Copy `.env.example` to `.env` and populate required values:

   | Variable | Description |
   | --- | --- |
   | `PORT` | HTTP listen port (default `5000`) |
   | `NODE_ENV` | Environment (`development` / `production`) |
   | `BEHIND_NGINX` | Set `true` only behind the same-host NGINX proxy in `deploy/nginx/` |
   | `CLIENT_URL` | Comma-separated allowed CORS origins (default `http://localhost:3000`) |
   | `DATABASE_URL` | PostgreSQL connection URL for the least-privilege runtime role (`backendstack_app`) |
   | `AUTH_DATABASE_URL` | PostgreSQL connection URL for the credential role (`backendstack_auth`) |
   | `DATABASE_CA_FILE` / `DATABASE_CA_PEM` | Trusted PostgreSQL CA certificate path or PEM content |
   | `JWT_SECRET` | Independent random signing secret (at least 32 bytes) |
   | `JWT_REFRESH_SECRET` | Independent random refresh signing secret (at least 32 bytes, distinct from `JWT_SECRET`) |
   | `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` | Razorpay credentials and webhook secret |
   | `GEMINI_API_KEY` | Gemini API key |
   | `AWS_REGION`, `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, `S3_BUCKET_NAME` | AWS S3 configuration |

   > **Note**: At startup, `src/server.cjs` validates both JWT secrets and runs `verifyRuntime` and `verifyAuth` to refuse owner database credentials or incomplete access migrations. Keep owner/migration credentials in `.env.migration.local` (gitignored) or an isolated migration environment.

3. **Install database security roles & access controls**

   Review [prisma/design/SECURITY.md](prisma/design/SECURITY.md) before applying to a database. Run a dry-run (rolls back automatically) or apply during cutover:

   ```bash
   npm run security:install
   npm run security:install -- --apply
   ```

4. **Start the API server**

   ```bash
   npm run dev
   ```

## Available Scripts

| Command | Description |
| --- | --- |
| `npm run build` | Generate Prisma client (`prisma generate`) |
| `npm run dev` | Start API in watch mode (`nodemon src/server.cjs`) |
| `npm run dev:server` | Start API (`node src/server.cjs`) |
| `npm run security:install` | Run database access-control dry-run installer (`node prisma/design/access-install.cjs`) |
| `npm test` | Run isolated test suite (`node --test tests/*.test.cjs`) |
| `node prisma/design/verify.cjs` | Run full catalog & learning checks (expects sibling [`backendstack-client`](https://github.com/tungagnaneswar/backendstack-client) dependencies) |

## Additional Documentation

- [Database Access Controls & Cutover Guide](prisma/design/SECURITY.md)
- [Prisma Design Scripts](prisma/design/README.md)
- [Curriculum Setup](prisma/curriculum/README.md)
- [NGINX Proxy Configuration](deploy/nginx/README.md)
