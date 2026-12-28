# BackendStack Java Spring Boot Server (`backendstack-server-java`)

Production-grade Java 21 + Spring Boot 3.5 + Spring Data JPA + Lombok backend powering `backendstack-client` (Next.js) with PostgreSQL Row-Level Security (RLS) and configurable AI Voice Interview personalities.

## Standard Spring Boot Layered Structure

```text
src/main/java/com/example/backendstack/
├── BackendStackApplication.java      # Entry point + .env loader
├── config/                           # Spring Boot, JPA, RestClient & Datasource configuration
│   ├── AppProperties.java
│   ├── DataSourceConfig.java         # Dual HikariCP pools + EntityManagerFactory + RlsJpaTransactionManager
│   ├── RlsJpaTransactionManager.java # Transaction-local PostgreSQL bs.session / bs.webhook binder for JPA
│   └── WebMvcConfig.java
├── security/                         # Security filters, JWT, RBAC & RLS guards
│   ├── SecurityConfig.java           # Stateless SecurityFilterChain, CORS, BCrypt(12)
│   ├── JwtAuthenticationFilter.java  # Cookie/Bearer JWT check + fresh UserRepository.findCurrentActor() lookup
│   ├── JwtUtil.java                  # Dual-secret HS256 access & refresh JWT utility
│   ├── SecurityHeadersFilter.java
│   ├── RequestSizeLimitFilter.java   # 128 KB max JSON guard
│   ├── AccountHeaderFilter.java      # X-Account-Id stale-tab guard (409)
│   ├── DatabasePrivilegeVerifier.java# Startup least-privilege & RLS verification
│   ├── PermissionService.java        # @perm authorization evaluator for @PreAuthorize
│   ├── SessionContext.java           # Thread-local PostgreSQL RLS scope holder
│   └── UserPrincipal.java
├── controller/                       # REST controllers
├── service/                          # Business logic, Voice AI engines & external clients
├── repository/                       # Spring Data JpaRepository interfaces & PostgreSQL SessionDb runner
├── entity/                           # JPA @Entity classes (Lombok @Getter/@Setter/@NoArgsConstructor)
├── dto/                              # Strongly-typed request/response DTO records & API envelopes
├── mapper/                           # Entity/JSONB -> DTO mappers
├── exception/                        # ApiException & safe GlobalExceptionHandler
├── util/                             # CryptoUtil, DotEnvLoader, RateLimiterUtil, ValidationUtil
└── constants/                        # SecurityConstants & ContentConstants
```

## Database, SSL & Deployment Assets

- **`ca.pem`**: Database SSL root certificate (ignored by Git via `*.pem`).
- **`db/` & `src/main/resources/db/migrations/`**: PostgreSQL schema, RLS policies (`db/design/05-access.sql`), and incremental migrations (including `010_add_interviewer_personality_to_sessions.sql`).
- **`deploy/nginx/`**: Dedicated-host NGINX reverse-proxy configuration (`backendstack.conf`) and production deployment guide.

## Running & Integrating with `backendstack-client`

1. Configure `.env` (copy `.env.example` to `.env`, set DB credentials, JWT secrets, and place your DB CA certificate at `./ca.pem` if using `DATABASE_CA_FILE=ca.pem`).
2. Build and run on port `5000`:
   ```bash
   mvn clean package
   java -jar target/backendstack-server-java-1.0.0.jar
   ```
3. In `backendstack-client`:
   ```bash
   npm run dev
   ```
   `backendstack-client/next.config.ts` rewrites `/api/:path*` to `API_URL` (`http://127.0.0.1:5000/api`), and `src/shared/api/catalog.ts` fetches catalog routes from `API_URL`.
